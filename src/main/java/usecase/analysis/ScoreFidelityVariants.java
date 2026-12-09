package usecase.analysis;

import io.github.ericmedvet.jgea.core.representation.graph.Graph;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedMap;
import mappers.QueryMapper;
import mappers.QueryMapper.ArcType;
import mappers.QueryMapper.OperatorRepresentation;
import problem.utils.PrivacyMetricChoice;
import usecase.common.parallel.Parallelism;
import usecase.geolife.mobility.GeoLifeMobilityStreamAnonymizationProblem;
import usecase.geolife.mobility.GeoLifeTupleReader;
import usecase.lcl.flow.LclFlowStreamAnonymizationProblem;
import usecase.lcl.flow.LclFlowTupleReader;

/**
 * Scores the fidelity of selected anonymization queries over a set of variants of the target
 * query, i.e. with different parallelism degrees.
 *
 * <p>The variants file has one variant per line, {@code name: operator=degree,...}; blank lines
 * and lines starting with {@code #} are ignored. The sequential variant (all degrees 1), named
 * {@code sequential}, is always scored first: its score is the surrogate fidelity used during the
 * search. The output CSV has the manifest columns, one {@code fidelity_<name>} column per variant,
 * {@code fidelity_surrogate}, {@code fidelity_worst} (minimum over all variants, sequential
 * included), and {@code fidelity_worst_variant}.
 */
public final class ScoreFidelityVariants {

    private static final String SEQUENTIAL = "sequential";

    private ScoreFidelityVariants() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> options = parseNamedArgs(args);
        String useCase = required(options, "use-case");
        Path manifestPath = Path.of(required(options, "manifest"));
        Path variantsPath = Path.of(required(options, "variants"));
        Path outputPath = Path.of(required(options, "output"));
        String inputCsvPath = options.getOrDefault("input-csv-path", defaultInputCsvPath(useCase));

        SequencedMap<String, Parallelism> variants = readVariants(variantsPath);
        FidelityScorer scorer = scorer(useCase, inputCsvPath);
        RescoreIndividuals.CsvTable table = RescoreIndividuals.readCsv(manifestPath);
        if (!table.header().contains("individual")) {
            throw new IllegalArgumentException("Manifest is missing required column: individual");
        }

        List<Map<String, String>> rows = new ArrayList<>();
        for (int rowIndex = 0; rowIndex < table.rows().size(); rowIndex++) {
            Map<String, String> row = table.rows().get(rowIndex);
            Graph<OperatorRepresentation, ArcType> anonymizationQuery = QueryMapper.parseGraphFromString(row.get("individual").trim());
            long start = System.currentTimeMillis();
            SequencedMap<String, Double> scores = scorer.computeFidelityScoresForGivenAnonymizationQueryAndVariants(anonymizationQuery, variants);
            rows.add(outputRow(row, scores));
            System.out.printf(
                    Locale.ROOT,
                    "Scored %d/%d (seed %s): surrogate %.6f, worst %.6f (%s), search-time %s, %.1f s%n",
                    rowIndex + 1,
                    table.rows().size(),
                    row.getOrDefault("seed", "?"),
                    scores.get(SEQUENTIAL),
                    worst(scores).getValue(),
                    worst(scores).getKey(),
                    row.getOrDefault("fidelity", "?"),
                    (System.currentTimeMillis() - start) / 1000.0);
        }

        LinkedHashSet<String> header = new LinkedHashSet<>(table.header());
        for (String name : variants.keySet()) {
            header.add("fidelity_" + name);
        }
        header.addAll(List.of("fidelity_surrogate", "fidelity_worst", "fidelity_worst_variant"));
        RescoreIndividuals.writeCsv(outputPath, List.copyOf(header), rows);
        System.out.printf(Locale.ROOT, "Wrote %d rows to %s%n", rows.size(), outputPath);
        System.exit(0);
    }

    private static Map<String, String> outputRow(Map<String, String> row, SequencedMap<String, Double> scores) {
        Map<String, String> output = new LinkedHashMap<>(row);
        for (Map.Entry<String, Double> score : scores.entrySet()) {
            output.put("fidelity_" + score.getKey(), format(score.getValue()));
        }
        Map.Entry<String, Double> worst = worst(scores);
        output.put("fidelity_surrogate", format(scores.get(SEQUENTIAL)));
        output.put("fidelity_worst", format(worst.getValue()));
        output.put("fidelity_worst_variant", worst.getKey());
        return output;
    }

    /** Lowest score; on ties, the first variant in file order (the sequential one comes first). */
    private static Map.Entry<String, Double> worst(SequencedMap<String, Double> scores) {
        Map.Entry<String, Double> worst = null;
        for (Map.Entry<String, Double> score : scores.entrySet()) {
            if (worst == null || score.getValue() < worst.getValue()) {
                worst = score;
            }
        }
        return worst;
    }

    static SequencedMap<String, Parallelism> readVariants(Path path) throws IOException {
        SequencedMap<String, Parallelism> variants = new LinkedHashMap<>();
        variants.put(SEQUENTIAL, Parallelism.SEQUENTIAL);
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("Expected 'name: operator=degree,...' in " + path + ": " + line);
            }
            String name = trimmed.substring(0, colon).trim();
            Parallelism parallelism = Parallelism.parse(trimmed.substring(colon + 1));
            if (name.equals(SEQUENTIAL)) {
                if (!parallelism.equals(Parallelism.SEQUENTIAL)) {
                    throw new IllegalArgumentException("Variant 'sequential' must not set any degree");
                }
                continue;
            }
            if (variants.put(name, parallelism) != null) {
                throw new IllegalArgumentException("Duplicate variant name in " + path + ": " + name);
            }
        }
        return variants;
    }

    private interface FidelityScorer {
        SequencedMap<String, Double> computeFidelityScoresForGivenAnonymizationQueryAndVariants(
                Graph<OperatorRepresentation, ArcType> anonymizationQuery,
                SequencedMap<String, Parallelism> variants);
    }

    private static FidelityScorer scorer(String useCase, String inputCsvPath) {
        // Privacy and semantics are not scored here; the constructors only need valid settings.
        return switch (normalize(useCase)) {
            case "lcl-flow" -> new LclFlowStreamAnonymizationProblem(
                    inputCsvPath, PrivacyMetricChoice.LINKAGE_ATTACK_TOP_K_CONTAINMENT, 0.02, 20)::computeFidelityScoresForGivenAnonymizationQueryAndVariants;
            case "geolife-mobility" -> new GeoLifeMobilityStreamAnonymizationProblem(
                    inputCsvPath, PrivacyMetricChoice.LINKAGE_ATTACK_TOP_K_CONTAINMENT, 0.02, 20)::computeFidelityScoresForGivenAnonymizationQueryAndVariants;
            default -> throw new IllegalArgumentException("Unknown use case: " + useCase);
        };
    }

    private static String defaultInputCsvPath(String useCase) {
        return switch (normalize(useCase)) {
            case "lcl-flow" -> LclFlowTupleReader.DEFAULT_RESOURCE;
            case "geolife-mobility" -> GeoLifeTupleReader.DEFAULT_RESOURCE;
            default -> throw new IllegalArgumentException("Unknown use case: " + useCase);
        };
    }

    private static String normalize(String useCase) {
        return useCase.trim().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.12g", value);
    }

    private static Map<String, String> parseNamedArgs(String[] args) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException(
                        "Usage: --use-case lcl-flow|geolife-mobility --manifest queries.csv --variants variants.txt"
                                + " --output scores.csv [--input-csv-path datasets/...]");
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
