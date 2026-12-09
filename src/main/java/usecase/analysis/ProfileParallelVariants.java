package usecase.analysis;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import query.LiebreContext;
import usecase.common.Tuple;
import usecase.common.flow.StreamFlowInstrumentation;
import usecase.common.parallel.Parallelism;
import usecase.geolife.mobility.GeoLifeMobilityMainQuery;
import usecase.geolife.mobility.GeoLifeTupleReader;
import usecase.lcl.flow.LclFlowAllFieldsMainQuery;
import usecase.lcl.flow.LclFlowTupleReader;

/**
 * Runs the target query on the original input with each parallelism spec of a file (one
 * {@code operator=degree,...} per line) and writes its flow profile, with the same instrumentation
 * settings as the search. The profiles show how evenly each edge's tuples are spread over the
 * replicas; python/generate_parallel_variants.py uses them to pick balanced variants.
 *
 * <p>Output: for each spec, a line {@code SPEC <spec>} followed by one line per stream,
 * {@code FLOW <stream> tuples=[...]}.
 */
public final class ProfileParallelVariants {

    private ProfileParallelVariants() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> options = parseNamedArgs(args);
        String useCase = required(options, "use-case").trim().toLowerCase(Locale.ROOT).replace('_', '-');
        List<String> specs = Files.readAllLines(Path.of(required(options, "specs")), StandardCharsets.UTF_8);
        Path outputPath = Path.of(required(options, "output"));
        LiebreContext.setSingleQueryExecution(false);
        Function<Parallelism, StreamFlowInstrumentation.Snapshot> profiler = profiler(useCase);

        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            int done = 0;
            for (String spec : specs) {
                if (spec.isBlank()) {
                    continue;
                }
                StreamFlowInstrumentation.Snapshot profile = profiler.apply(Parallelism.parse(spec));
                writer.write("SPEC " + spec.trim());
                writer.newLine();
                for (int i = 0; i < profile.streamNames().size(); i++) {
                    writer.write("FLOW " + profile.streamNames().get(i) + " tuples=" + Arrays.toString(profile.tupleCounts()[i]));
                    writer.newLine();
                }
                writer.flush();
                System.out.printf(Locale.ROOT, "Profiled %d/%d: %s%n", ++done, specs.size(), spec.trim());
            }
        }
        System.exit(0);
    }

    /** Runs the target query of one use case on its original input, with the search's settings. */
    private static Function<Parallelism, StreamFlowInstrumentation.Snapshot> profiler(String useCase) {
        return switch (useCase) {
            case "lcl-flow" -> {
                List<Tuple> input = LclFlowTupleReader.loadUnchecked(LclFlowTupleReader.DEFAULT_RESOURCE);
                long min = input.stream().mapToLong(Tuple::getTimestamp).min().orElseThrow();
                long max = input.stream().mapToLong(Tuple::getTimestamp).max().orElseThrow();
                LclFlowAllFieldsMainQuery.Settings settings =
                        LclFlowAllFieldsMainQuery.Settings.defaults().withInstrumentationRange(min, max);
                yield parallelism -> LclFlowAllFieldsMainQuery.process(input, "main", settings, parallelism).flow();
            }
            case "geolife-mobility" -> {
                List<Tuple> input = GeoLifeTupleReader.loadUnchecked(GeoLifeTupleReader.DEFAULT_RESOURCE);
                long min = input.stream().mapToLong(Tuple::getTimestamp).min().orElseThrow();
                long max = input.stream().mapToLong(Tuple::getTimestamp).max().orElseThrow();
                GeoLifeMobilityMainQuery.Settings defaults = GeoLifeMobilityMainQuery.Settings.defaults();
                // Same padding as GeoLifeMobilityStreamAnonymizationProblem: aggregates emit at the window start.
                GeoLifeMobilityMainQuery.Settings settings = defaults.withInstrumentationRange(
                        min - Math.max(defaults.userWindowSizeMillis(), defaults.cellWindowSizeMillis()),
                        max);
                yield parallelism -> GeoLifeMobilityMainQuery.process(input, "main", settings, parallelism).flow();
            }
            default -> throw new IllegalArgumentException("Unknown use case: " + useCase);
        };
    }

    private static Map<String, String> parseNamedArgs(String[] args) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException(
                        "Usage: --use-case lcl-flow|geolife-mobility --specs specs.txt --output profiles.txt");
            }
            values.put(args[i].substring(2), args[++i]);
        }
        return values;
    }

    private static String required(Map<String, String> values, String key) {
        String value = values.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required argument: --" + key);
        }
        return value;
    }
}
