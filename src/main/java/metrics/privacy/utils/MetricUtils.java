package metrics.privacy.utils;

public class MetricUtils {

    // Helper to check if a vector contains only NaN values
    public static boolean isAllNaN(double[] vector) {
        for (double v : vector) {
            if (!Double.isNaN(v)) return false;
        }
        return true;
    }
}
