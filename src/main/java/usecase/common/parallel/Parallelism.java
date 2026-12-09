package usecase.common.parallel;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parallelism degree of each operator of a target query, by operator name (the operator id
 * without the query id). Operators that are not listed have degree 1, so {@link #SEQUENTIAL} is
 * the target query as used during the search.
 */
public record Parallelism(Map<String, Integer> degrees) {

    public static final Parallelism SEQUENTIAL = new Parallelism(Map.of());

    public Parallelism {
        for (Map.Entry<String, Integer> entry : degrees.entrySet()) {
            if (entry.getValue() == null || entry.getValue() < 1) {
                throw new IllegalArgumentException("Parallelism degree of " + entry.getKey() + " must be at least 1");
            }
        }
        degrees = Map.copyOf(degrees);
    }

    /** Parses {@code name=degree} pairs separated by commas, e.g. {@code user-visit=2,cell-hotspot=4}. */
    public static Parallelism parse(String spec) {
        Map<String, Integer> degrees = new LinkedHashMap<>();
        if (spec != null && !spec.isBlank()) {
            for (String pair : spec.split(",")) {
                String[] parts = pair.trim().split("=");
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected name=degree, found: " + pair);
                }
                degrees.put(parts[0].trim(), Integer.parseInt(parts[1].trim()));
            }
        }
        return new Parallelism(degrees);
    }

    public int degree(String operatorName) {
        return degrees.getOrDefault(operatorName, 1);
    }
}
