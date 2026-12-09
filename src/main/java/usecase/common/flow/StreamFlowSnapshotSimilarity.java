package usecase.common.flow;

import java.util.Arrays;
import java.util.List;

public final class StreamFlowSnapshotSimilarity {

    private static final double TUPLE_WORST_CASE_ERROR = 2.0;
    private static final double KEY_WORST_CASE_ERROR = 1.0;

    private final StreamFlowInstrumentation.Snapshot profileOnOriginalData;
    private final double dMax;

    public StreamFlowSnapshotSimilarity(StreamFlowInstrumentation.Snapshot profileOnOriginalData) {
        if (profileOnOriginalData == null) {
            throw new IllegalArgumentException("Original profile cannot be null");
        }
        this.profileOnOriginalData = copyOf(profileOnOriginalData);
        this.dMax = calculateDMax(this.profileOnOriginalData);
    }

    public double apply(StreamFlowInstrumentation.Snapshot profileOnModifiedData) {
        if (profileOnModifiedData == null) {
            return 0.0;
        }
        validateCompatible(profileOnOriginalData, profileOnModifiedData);
        double distance = Math.sqrt(
                sumOfSquaredRelativeErrors(profileOnOriginalData.tupleCounts(), profileOnModifiedData.tupleCounts())
                        + sumOfSquaredRelativeErrors(profileOnOriginalData.keyCounts(), profileOnModifiedData.keyCounts()));
        if (dMax == 0.0) {
            return distance == 0.0 ? 1.0 : 0.0;
        }
        return Math.max(0.0, 1.0 - distance / dMax);
    }

    /**
     * Checks that two profiles of the same query, run with different query ids, list the same
     * streams in the same order; rows are compared by position, so a mismatch would silently
     * compare different streams.
     */
    public static void requireSameStreams(
            StreamFlowInstrumentation.Snapshot profileOnOriginalData,
            String queryIdOnOriginalData,
            StreamFlowInstrumentation.Snapshot profileOnModifiedData,
            String queryIdOnModifiedData) {
        List<String> namesOnOriginalData = profileOnOriginalData.streamNames().stream()
                .map(name -> name.replace(queryIdOnOriginalData, "<query>"))
                .toList();
        List<String> namesOnModifiedData = profileOnModifiedData.streamNames().stream()
                .map(name -> name.replace(queryIdOnModifiedData, "<query>"))
                .toList();
        if (!namesOnOriginalData.equals(namesOnModifiedData)) {
            throw new IllegalStateException("Flow profiles list different streams: " + namesOnOriginalData + " vs " + namesOnModifiedData);
        }
    }

    public static StreamFlowInstrumentation.Snapshot emptyLike(StreamFlowInstrumentation.Snapshot snapshot) {
        return new StreamFlowInstrumentation.Snapshot(
                snapshot.streamNames(),
                snapshot.minTimestamp(),
                snapshot.maxTimestamp(),
                snapshot.timeBins(),
                new long[snapshot.tupleCounts().length][snapshot.timeBins()],
                new long[snapshot.keyCounts().length][snapshot.timeBins()]);
    }

    private static StreamFlowInstrumentation.Snapshot copyOf(StreamFlowInstrumentation.Snapshot snapshot) {
        return new StreamFlowInstrumentation.Snapshot(
                List.copyOf(snapshot.streamNames()),
                snapshot.minTimestamp(),
                snapshot.maxTimestamp(),
                snapshot.timeBins(),
                copyMatrix(snapshot.tupleCounts()),
                copyMatrix(snapshot.keyCounts()));
    }

    private static long[][] copyMatrix(long[][] matrix) {
        long[][] copy = new long[matrix.length][];
        for (int row = 0; row < matrix.length; row++) {
            copy[row] = Arrays.copyOf(matrix[row], matrix[row].length);
        }
        return copy;
    }

    private static double calculateDMax(StreamFlowInstrumentation.Snapshot profileOnOriginalData) {
        double sum = 0.0;
        sum += worstCaseSum(profileOnOriginalData.tupleCounts(), TUPLE_WORST_CASE_ERROR);
        sum += worstCaseSum(profileOnOriginalData.keyCounts(), KEY_WORST_CASE_ERROR);
        return Math.sqrt(sum);
    }

    private static double worstCaseSum(long[][] matrix, double worstCaseError) {
        double sum = 0.0;
        for (long[] row : matrix) {
            for (long value : row) {
                if (value > 0L) {
                    sum += worstCaseError * worstCaseError;
                }
            }
        }
        return sum;
    }

    private static double sumOfSquaredRelativeErrors(long[][] countsOnOriginalData, long[][] countsOnModifiedData) {
        double sum = 0.0;
        for (int row = 0; row < countsOnOriginalData.length; row++) {
            for (int col = 0; col < countsOnOriginalData[row].length; col++) {
                sum += squaredRelativeError(countsOnOriginalData[row][col], countsOnModifiedData[row][col]);
            }
        }
        return sum;
    }

    private static double squaredRelativeError(long countOnOriginalData, long countOnModifiedData) {
        if (countOnOriginalData == 0L) {
            return countOnModifiedData == 0L ? 0.0 : 1.0;
        }
        double relativeError = Math.abs((double) countOnOriginalData - countOnModifiedData) / countOnOriginalData;
        return relativeError * relativeError;
    }

    private static void validateCompatible(
            StreamFlowInstrumentation.Snapshot profileOnOriginalData,
            StreamFlowInstrumentation.Snapshot profileOnModifiedData) {
        if (profileOnOriginalData == null) {
            throw new IllegalArgumentException("Original profile cannot be null");
        }
        if (profileOnOriginalData.minTimestamp() != profileOnModifiedData.minTimestamp()
                || profileOnOriginalData.maxTimestamp() != profileOnModifiedData.maxTimestamp()
                || profileOnOriginalData.timeBins() != profileOnModifiedData.timeBins()
                || profileOnOriginalData.streamNames().size() != profileOnModifiedData.streamNames().size()) {
            throw new IllegalArgumentException("Flow snapshots are not compatible");
        }
        validateMatrixShape(profileOnOriginalData.streamNames(), profileOnOriginalData.tupleCounts(), profileOnOriginalData.timeBins());
        validateMatrixShape(profileOnOriginalData.streamNames(), profileOnOriginalData.keyCounts(), profileOnOriginalData.timeBins());
        validateMatrixShape(profileOnModifiedData.streamNames(), profileOnModifiedData.tupleCounts(), profileOnModifiedData.timeBins());
        validateMatrixShape(profileOnModifiedData.streamNames(), profileOnModifiedData.keyCounts(), profileOnModifiedData.timeBins());
    }

    private static void validateMatrixShape(List<String> streamNames, long[][] matrix, int timeBins) {
        if (matrix.length != streamNames.size()) {
            throw new IllegalArgumentException("Matrix row count does not match stream names");
        }
        for (long[] row : matrix) {
            if (row.length != timeBins) {
                throw new IllegalArgumentException("Matrix column count does not match time bins");
            }
        }
    }
}
