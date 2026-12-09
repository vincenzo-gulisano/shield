package usecase.geolife.mobility;

import grammar.generator.FieldType;
import io.github.ericmedvet.jgea.core.problem.SimpleMOProblem;
import io.github.ericmedvet.jgea.core.representation.graph.Graph;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import mappers.QueryMapper.ArcType;
import mappers.QueryMapper.OperatorRepresentation;
import metrics.privacy.KAnonymityPrivacyCardinality;
import metrics.privacy.LinkageAttackPrivacy;
import problem.utils.PrivacyMetricChoice;
import query.LiebreAnonymizationQueryFromGraph;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import query.LiebreContext;
import usecase.common.QueryTimeoutException;
import usecase.common.Tuple;
import usecase.common.TupleMatchingScore;
import usecase.common.flow.StreamFlowInstrumentation;
import usecase.common.flow.StreamFlowSnapshotSimilarity;
import usecase.common.parallel.Parallelism;

public class GeoLifeMobilityStreamAnonymizationProblem implements
        SimpleMOProblem<Graph<OperatorRepresentation, ArcType>, Double> {

    public static final List<String> LINKAGE_ATTACK_QUASI_IDENTIFIER_ATTRIBUTES = List.of("f1", "f2");
    public static final Map<String, FieldType> LINKAGE_ATTACK_QUASI_IDENTIFIER_TYPES = Map.of(
            "f1", FieldType.CONTINUOUS_NUMERIC,
            "f2", FieldType.CONTINUOUS_NUMERIC);

    private static final Logger LOGGER = LoggerFactory.getLogger(GeoLifeMobilityStreamAnonymizationProblem.class);
    private static final AtomicLong QUERY_COUNTER = new AtomicLong(0L);
    private static final AtomicLong TIMEOUT_COUNTER = new AtomicLong(0L);
    private static final SequencedMap<String, Comparator<Double>> OBJECTIVES = new TreeMap<>(
            Map.ofEntries(
                    Map.entry("privacy", ((Comparator<Double>) Double::compareTo).reversed()),
                    Map.entry("semantics", ((Comparator<Double>) Double::compareTo).reversed()),
                    Map.entry("fidelity", ((Comparator<Double>) Double::compareTo).reversed())));

    static {
        LiebreContext.setSingleQueryExecution(false);
    }

    private final String inputCsvPath;
    private final PrivacyMetricChoice privacyMetricChoice;
    private final double semanticsF1Threshold;
    private final List<Tuple> inputTuples;
    private final GeoLifeMobilityMainQuery.Settings querySettings;
    private final GeoLifeMobilityMainQuery.QueryResult baselineOutcome;
    private final KAnonymityPrivacyCardinality kAnonymityPrivacy;
    private final LinkageAttackPrivacy linkageAttackPrivacy;
    private final StreamFlowSnapshotSimilarity fidelitySimilarity;
    private final Map<Parallelism, StreamFlowInstrumentation.Snapshot> variantBaselineFlows = new ConcurrentHashMap<>();

    public GeoLifeMobilityStreamAnonymizationProblem(
            String inputCsvPath,
            PrivacyMetricChoice privacyMetricChoice,
            double semanticsF1Threshold,
            int k) {
        this.inputCsvPath = inputCsvPath;
        this.privacyMetricChoice = privacyMetricChoice;
        this.semanticsF1Threshold = semanticsF1Threshold;
        this.inputTuples = GeoLifeTupleReader.loadUnchecked(inputCsvPath);
        long minTimestamp = this.inputTuples.stream().mapToLong(Tuple::getTimestamp).min().orElseThrow();
        long maxTimestamp = this.inputTuples.stream().mapToLong(Tuple::getTimestamp).max().orElseThrow();
        GeoLifeMobilityMainQuery.Settings defaultSettings = GeoLifeMobilityMainQuery.Settings.defaults();
        long maxWindowSizeMillis = Math.max(
                defaultSettings.userWindowSizeMillis(),
                defaultSettings.cellWindowSizeMillis());
        /*
         * Liebre time aggregates emit output tuples at the window left boundary
         * (the window start timestamp). The first aggregate output can therefore
         * be earlier than the first source tuple by up to the largest window size.
         * If the aggregate convention changes to right-boundary timestamps, move
         * this padding to the upper bound instead: keep the input minimum here and
         * use maxTimestamp + maxWindowSizeMillis as the upper instrumentation bound.
         */
        this.querySettings = defaultSettings.withInstrumentationRange(
                minTimestamp - maxWindowSizeMillis,
                maxTimestamp);
        GeoLifeMobilityContributorCondition.initializeFromProvenance(this.inputTuples, querySettings);
        this.baselineOutcome = GeoLifeMobilityMainQuery.process(this.inputTuples, "main", querySettings);
        this.kAnonymityPrivacy = usesKAnonymityMetric(privacyMetricChoice)
                ? new KAnonymityPrivacyCardinality(
                        this.inputTuples,
                        k,
                        List.of(Tuple.getFieldNames(this.inputTuples.get(0).getNumFields())))
                : null;
        this.linkageAttackPrivacy = usesLinkageAttackMetric(privacyMetricChoice)
                ? new LinkageAttackPrivacy(
                        this.inputTuples,
                        k,
                        LINKAGE_ATTACK_QUASI_IDENTIFIER_ATTRIBUTES,
                        LINKAGE_ATTACK_QUASI_IDENTIFIER_TYPES)
                : null;
        this.fidelitySimilarity = new StreamFlowSnapshotSimilarity(baselineOutcome.flow());
    }

    @Override
    public SequencedMap<String, Comparator<Double>> comparators() {
        return OBJECTIVES;
    }

    @Override
    public Function<Graph<OperatorRepresentation, ArcType>, SequencedMap<String, Double>> qualityFunction() {
        return graph -> {
            SequencedMap<String, Double> qualities = new TreeMap<>();
            String queryId = "GEOLIFE-MOBILITY-" + QUERY_COUNTER.getAndIncrement();
            try {
                LiebreAnonymizationQueryFromGraph executor = new LiebreAnonymizationQueryFromGraph();
                List<Tuple> modifiedEvents = sortedByTimestampAndKey(
                        executor.processAnonymizationQuery(graph, inputTuples));

                qualities.put("privacy", privacyScore(modifiedEvents));
                if (modifiedEvents.isEmpty()) {
                    qualities.put("fidelity", fidelitySimilarity.apply(
                            StreamFlowSnapshotSimilarity.emptyLike(baselineOutcome.flow())));
                    qualities.put("semantics", baselineOutcome.outputTuples().isEmpty() ? 1.0 : 0.0);
                    return qualities;
                }

                GeoLifeMobilityMainQuery.QueryResult modifiedOutcome =
                        GeoLifeMobilityMainQuery.process(modifiedEvents, queryId, querySettings);
                qualities.put("fidelity", fidelitySimilarity.apply(modifiedOutcome.flow()));
                qualities.put("semantics", TupleMatchingScore.f1(
                        TupleMatchingScore.groupByTimestampAndKey(baselineOutcome.outputTuples()),
                        TupleMatchingScore.groupByTimestampAndKey(modifiedOutcome.outputTuples()),
                        semanticsF1Threshold));
                return qualities;
            } catch (QueryTimeoutException e) {
                // A target query that does not finish in time gets the worst scores, so the run continues.
                LOGGER.warn("TIMEOUT {}: {}; scored 0 on all objectives ({} timeouts out of {} queries so far)",
                        queryId, e.getMessage(), TIMEOUT_COUNTER.incrementAndGet(), QUERY_COUNTER.get());
                qualities.put("privacy", 0.0);
                qualities.put("semantics", 0.0);
                qualities.put("fidelity", 0.0);
                return qualities;
            } catch (Exception e) {
                throw new RuntimeException(
                        "Error executing GeoLife mobility query " + queryId + " for graph " + graph
                                + " on " + inputCsvPath,
                        e);
            }
        };
    }

    /**
     * Fidelity of the anonymization query for each variant of the target query, by variant name.
     * The synthetic stream is generated once; each variant runs on the original input once (cached
     * across calls) and on the synthetic stream. The sequential variant uses the same baseline as
     * the search, so its score is the surrogate fidelity. A variant that times out scores 0.
     */
    public SequencedMap<String, Double> computeFidelityScoresForGivenAnonymizationQueryAndVariants(
            Graph<OperatorRepresentation, ArcType> anonymizationQuery,
            SequencedMap<String, Parallelism> variants) {
        List<Tuple> modifiedEvents;
        try {
            modifiedEvents = sortedByTimestampAndKey(
                    new LiebreAnonymizationQueryFromGraph().processAnonymizationQuery(anonymizationQuery, inputTuples));
        } catch (Exception e) {
            throw new RuntimeException("Error executing anonymization query for anonymizationQuery " + anonymizationQuery, e);
        }
        SequencedMap<String, Double> scores = new LinkedHashMap<>();
        for (Map.Entry<String, Parallelism> variant : variants.entrySet()) {
            StreamFlowInstrumentation.Snapshot baselineFlow = variantBaselineFlows.computeIfAbsent(
                    variant.getValue(),
                    parallelism -> parallelism.equals(Parallelism.SEQUENTIAL)
                            ? baselineOutcome.flow()
                            : GeoLifeMobilityMainQuery.process(inputTuples, "main", querySettings, parallelism).flow());
            if (modifiedEvents.isEmpty()) {
                scores.put(variant.getKey(), new StreamFlowSnapshotSimilarity(baselineFlow)
                        .apply(StreamFlowSnapshotSimilarity.emptyLike(baselineFlow)));
                continue;
            }
            String queryId = "GEOLIFE-MOBILITY-" + QUERY_COUNTER.getAndIncrement();
            try {
                StreamFlowInstrumentation.Snapshot modifiedFlow =
                        GeoLifeMobilityMainQuery.process(modifiedEvents, queryId, querySettings, variant.getValue()).flow();
                StreamFlowSnapshotSimilarity.requireSameStreams(baselineFlow, "main", modifiedFlow, queryId);
                scores.put(variant.getKey(), new StreamFlowSnapshotSimilarity(baselineFlow).apply(modifiedFlow));
            } catch (QueryTimeoutException e) {
                LOGGER.warn("TIMEOUT {} (variant {}): {}; fidelity scored 0",
                        queryId, variant.getKey(), e.getMessage());
                scores.put(variant.getKey(), 0.0);
            }
        }
        return scores;
    }

    private double privacyScore(List<Tuple> modifiedEvents) {
        return switch (privacyMetricChoice) {
            case K_ANONYMITY_CARDINALITY_Q99 -> requireKAnonymityPrivacy().applyWithQuantile99(
                    inputTuples,
                    modifiedEvents);
            case LINKAGE_ATTACK_TOP_K_CONTAINMENT -> requireLinkageAttackPrivacy().applyTopKContainment(modifiedEvents);
        };
    }

    private static List<Tuple> sortedByTimestampAndKey(List<Tuple> tuples) {
        return tuples.stream()
                .sorted(Comparator.comparingLong(Tuple::getTimestamp).thenComparing(Tuple::getKey))
                .collect(Collectors.toList());
    }

    private static boolean usesLinkageAttackMetric(PrivacyMetricChoice privacyMetricChoice) {
        return switch (privacyMetricChoice) {
            case LINKAGE_ATTACK_TOP_K_CONTAINMENT -> true;
            case K_ANONYMITY_CARDINALITY_Q99 -> false;
        };
    }

    private static boolean usesKAnonymityMetric(PrivacyMetricChoice privacyMetricChoice) {
        return switch (privacyMetricChoice) {
            case K_ANONYMITY_CARDINALITY_Q99 -> true;
            case LINKAGE_ATTACK_TOP_K_CONTAINMENT -> false;
        };
    }

    private KAnonymityPrivacyCardinality requireKAnonymityPrivacy() {
        if (kAnonymityPrivacy == null) {
            throw new IllegalStateException("K-anonymity privacy is not initialized for " + privacyMetricChoice);
        }
        return kAnonymityPrivacy;
    }

    private LinkageAttackPrivacy requireLinkageAttackPrivacy() {
        if (linkageAttackPrivacy == null) {
            throw new IllegalStateException("Linkage-attack privacy is not initialized for " + privacyMetricChoice);
        }
        return linkageAttackPrivacy;
    }
}
