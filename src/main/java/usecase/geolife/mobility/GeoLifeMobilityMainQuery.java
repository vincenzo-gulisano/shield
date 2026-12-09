package usecase.geolife.mobility;

import common.util.backoff.InactiveBackoff;
import component.operator.Operator;
import component.sink.Sink;
import component.source.Source;
import experimental.provenance.ProvenanceQueryTransformer;
import experimental.provenance.UIDFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import query.LiebreContext;
import query.Query;
import scheduling.basic.BasicLiebreScheduler;
import stream.BackoffStreamFactory;
import usecase.common.CollectionSourceFactory;
import usecase.common.QueryTimeoutException;
import usecase.common.Tuple;
import usecase.common.flow.InstrumentedStreamFactory;
import usecase.common.flow.StreamFlowInstrumentation;
import usecase.common.parallel.ParallelWiring;
import usecase.common.parallel.Parallelism;

public final class GeoLifeMobilityMainQuery {

    private static final long HOUR_MILLIS = 60L * 60L * 1000L;

    static {
        LiebreContext.setSingleQueryExecution(false);
    }

    private GeoLifeMobilityMainQuery() {
    }

    public static QueryResult process(List<Tuple> inputStream, String queryId, Settings settings) {
        return process(inputStream, queryId, settings, Parallelism.SEQUENTIAL);
    }

    /**
     * Runs the query with the given parallelism degrees. Operator names are {@code user-visit},
     * {@code stationary-visit}, {@code cell-key}, {@code cell-hotspot}, and {@code hotspot-filter};
     * with {@link Parallelism#SEQUENTIAL} the query is the one used during the search.
     */
    public static QueryResult process(
            List<Tuple> inputStream,
            String queryId,
            Settings settings,
            Parallelism parallelism) {
        if (inputStream == null || inputStream.isEmpty()) {
            throw new IllegalArgumentException("inputStream cannot be null or empty");
        }
        long minTimestamp = inputStream.stream().mapToLong(Tuple::getTimestamp).min().orElseThrow();
        long maxTimestamp = inputStream.stream().mapToLong(Tuple::getTimestamp).max().orElseThrow();
        long maxWindowSizeMillis = Math.max(settings.userWindowSizeMillis(), settings.cellWindowSizeMillis());
        /*
         * Liebre time aggregates emit output tuples at the window left boundary
         * (the window start timestamp). The first aggregate output can therefore
         * be earlier than the first source tuple by up to the largest window size.
         * If the aggregate convention changes to right-boundary timestamps, move
         * this padding to the upper bound instead: keep the input minimum here and
         * use maxTimestamp + maxWindowSizeMillis below.
         */
        long instrumentationMinTimestamp = settings.instrumentationMinTimestamp() == null
                ? minTimestamp - maxWindowSizeMillis
                : settings.instrumentationMinTimestamp();
        long instrumentationMaxTimestamp = settings.instrumentationMaxTimestamp() == null
                ? maxTimestamp
                : settings.instrumentationMaxTimestamp();

        StreamFlowInstrumentation instrumentation = new StreamFlowInstrumentation(
                instrumentationMinTimestamp,
                instrumentationMaxTimestamp,
                settings.timeBins());
        Query query = new Query(
                new BasicLiebreScheduler(),
                new InstrumentedStreamFactory(new BackoffStreamFactory(), instrumentation),
                settings.streamCapacity());
        query.setBackoff(1, 1, 1);
        BuiltQuery builtQuery = buildQuery(query, inputStream, queryId, settings, parallelism);

        runUntilSinksFinish(query, List.of(builtQuery.sink()), settings.maxWaitMillis(), "GeoLife mobility query");
        builtQuery.outputTuples().sort(Comparator.comparingLong(Tuple::getTimestamp).thenComparing(Tuple::getKey));
        return new QueryResult(List.copyOf(builtQuery.outputTuples()), instrumentation.snapshot());
    }

    public static ProvenanceQueryResult processWithProvenance(
            List<Tuple> inputStream,
            String queryId,
            Settings settings) {
        if (inputStream == null || inputStream.isEmpty()) {
            throw new IllegalArgumentException("inputStream cannot be null or empty");
        }
        Query original = new Query(settings.streamCapacity());
        original.setBackoff(1, 1, 1);
        BuiltQuery builtQuery = buildQuery(original, inputStream, queryId, settings, Parallelism.SEQUENTIAL);
        boolean uidsWereEnabled = UIDFactory.INSTANCE.isUIDsEnabled();
        if (!uidsWereEnabled) {
            UIDFactory.INSTANCE.enableUIDs();
        }
        try {
            Query provenanceQuery = new ProvenanceQueryTransformer().transform(original);
            runUntilSinksFinish(
                    provenanceQuery,
                    provenanceQuery.sinks(),
                    settings.maxWaitMillis(),
                    "GeoLife mobility provenance query");
            builtQuery.outputTuples().sort(Comparator.comparingLong(Tuple::getTimestamp).thenComparing(Tuple::getKey));
            return new ProvenanceQueryResult(List.copyOf(builtQuery.outputTuples()));
        } finally {
            if (!uidsWereEnabled) {
                UIDFactory.INSTANCE.disableUIDs();
            }
        }
    }

    private static BuiltQuery buildQuery(
            Query query,
            List<Tuple> inputStream,
            String queryId,
            Settings settings,
            Parallelism parallelism) {
        List<Tuple> outputTuples = Collections.synchronizedList(new ArrayList<>());
        Source<Tuple> source = query.addBaseSource(
                "source-" + queryId,
                CollectionSourceFactory.fromList(inputStream, 0L));
        // Each replica gets its own window; tuples reach the replicas by key (user, then cell).
        List<Operator<Tuple, Tuple>> userVisitAggregate = ParallelWiring.replicas(
                "user-visit-" + queryId,
                parallelism.degree("user-visit"),
                id -> query.addTimeAggregateOperator(
                        id,
                        settings.userWindowSizeMillis(),
                        settings.userWindowSlideMillis(),
                        new GeoLifeUserVisitWindow()));
        List<Operator<Tuple, Tuple>> stationaryVisitFilter = ParallelWiring.replicas(
                "stationary-visit-" + queryId,
                parallelism.degree("stationary-visit"),
                id -> query.addFilterOperator(id, tuple -> isStationaryVisit(tuple, settings)));
        List<Operator<Tuple, Tuple>> cellKeyMapper = ParallelWiring.replicas(
                "cell-key-" + queryId,
                parallelism.degree("cell-key"),
                id -> query.addMapOperator(id, tuple -> withCellKey(tuple, settings.gridSizeMeters())));
        List<Operator<Tuple, Tuple>> cellHotspotAggregate = ParallelWiring.replicas(
                "cell-hotspot-" + queryId,
                parallelism.degree("cell-hotspot"),
                id -> query.addTimeAggregateOperator(
                        id,
                        settings.cellWindowSizeMillis(),
                        settings.cellWindowSlideMillis(),
                        new GeoLifeCellHotspotWindow()));
        List<Operator<Tuple, Tuple>> hotspotFilter = ParallelWiring.replicas(
                "hotspot-filter-" + queryId,
                parallelism.degree("hotspot-filter"),
                id -> query.addFilterOperator(id, tuple -> isHotspot(tuple, settings)));
        Sink<Tuple> sink = query.addBaseSink("sink-" + queryId, event -> {
            if (event != null) {
                outputTuples.add(event);
            }
        });

        ParallelWiring.connect(query, List.of(source), userVisitAggregate);
        ParallelWiring.connect(query, userVisitAggregate, stationaryVisitFilter);
        ParallelWiring.connect(query, stationaryVisitFilter, cellKeyMapper);
        ParallelWiring.connect(query, cellKeyMapper, cellHotspotAggregate);
        ParallelWiring.connect(query, cellHotspotAggregate, hotspotFilter);
        if (hotspotFilter.size() == 1) {
            query.connect(hotspotFilter.get(0), sink, InactiveBackoff.INSTANCE);
        } else {
            ParallelWiring.connect(query, hotspotFilter, List.of(sink));
        }

        return new BuiltQuery(outputTuples, sink);
    }

    private static boolean isStationaryVisit(Tuple tuple, Settings settings) {
        return Double.isFinite(tuple.getField("f1"))
                && Double.isFinite(tuple.getField("f2"))
                && tuple.getField("f3") >= settings.minUserWindowSamples()
                && tuple.getField("f4") <= settings.maxUserWindowRadiusMeters();
    }

    private static Tuple withCellKey(Tuple tuple, double gridSizeMeters) {
        long cellX = (long) Math.floor(tuple.getField("f1") / gridSizeMeters);
        long cellY = (long) Math.floor(tuple.getField("f2") / gridSizeMeters);
        return new Tuple(tuple.getStimulus(), tuple.getTimestamp(), "cell_" + cellX + "_" + cellY, tuple.getFields());
    }

    private static boolean isHotspot(Tuple tuple, Settings settings) {
        return Double.isFinite(tuple.getField("f1"))
                && Double.isFinite(tuple.getField("f2"))
                && tuple.getField("f3") >= settings.minHotspotUsers()
                && tuple.getField("f4") >= settings.minHotspotVisits();
    }

    private static void runUntilSinksFinish(
            Query query,
            Collection<? extends Sink<?>> sinks,
            long maxWaitMillis,
            String description) {
        query.activate();
        long deadlineMillis = maxWaitMillis <= 0L
                ? Long.MAX_VALUE
                : System.currentTimeMillis() + maxWaitMillis;
        while (sinks.stream().anyMatch(Sink::isEnabled)) {
            if (System.currentTimeMillis() > deadlineMillis) {
                query.deActivate();
                throw new QueryTimeoutException(description + " did not finish within " + maxWaitMillis + " ms");
            }
            try {
                Thread.sleep(1L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        query.deActivate();
    }

    public record Settings(
            long userWindowSizeMillis,
            long userWindowSlideMillis,
            double minUserWindowSamples,
            double maxUserWindowRadiusMeters,
            double gridSizeMeters,
            long cellWindowSizeMillis,
            long cellWindowSlideMillis,
            double minHotspotUsers,
            double minHotspotVisits,
            int timeBins,
            int streamCapacity,
            long maxWaitMillis,
            Long instrumentationMinTimestamp,
            Long instrumentationMaxTimestamp) {

        public Settings {
            if (userWindowSizeMillis <= 0L || userWindowSlideMillis <= 0L
                    || cellWindowSizeMillis <= 0L || cellWindowSlideMillis <= 0L) {
                throw new IllegalArgumentException("Window sizes and slides must be positive");
            }
            if (minUserWindowSamples < 1d || maxUserWindowRadiusMeters < 0d
                    || gridSizeMeters <= 0d || minHotspotUsers < 1d || minHotspotVisits < 1d) {
                throw new IllegalArgumentException("Thresholds and grid size must be positive");
            }
            if (streamCapacity <= 0) {
                throw new IllegalArgumentException("streamCapacity must be positive");
            }
            if (timeBins <= 0) {
                throw new IllegalArgumentException("timeBins must be positive");
            }
            if (maxWaitMillis < 0L) {
                throw new IllegalArgumentException("maxWaitMillis cannot be negative");
            }
            if (instrumentationMinTimestamp != null && instrumentationMaxTimestamp != null
                    && instrumentationMaxTimestamp < instrumentationMinTimestamp) {
                throw new IllegalArgumentException("Instrumentation max timestamp cannot be lower than min timestamp");
            }
        }

        public Settings withInstrumentationRange(long minTimestamp, long maxTimestamp) {
            return new Settings(
                    userWindowSizeMillis,
                    userWindowSlideMillis,
                    minUserWindowSamples,
                    maxUserWindowRadiusMeters,
                    gridSizeMeters,
                    cellWindowSizeMillis,
                    cellWindowSlideMillis,
                    minHotspotUsers,
                    minHotspotVisits,
                    timeBins,
                    streamCapacity,
                    maxWaitMillis,
                    minTimestamp,
                    maxTimestamp);
        }

        public static Settings defaults() {
            return new Settings(
                    6L * HOUR_MILLIS,
                    6L * HOUR_MILLIS,
                    2d,
                    1_000d,
                    2_000d,
                    24L * HOUR_MILLIS,
                    24L * HOUR_MILLIS,
                    3d,
                    3d,
                    10,
                    10_000,
                    120_000L,
                    null,
                    null);
        }
    }

    public record QueryResult(List<Tuple> outputTuples, StreamFlowInstrumentation.Snapshot flow) {
    }

    public record ProvenanceQueryResult(List<Tuple> outputTuples) {
    }

    private record BuiltQuery(List<Tuple> outputTuples, Sink<Tuple> sink) {
    }
}
