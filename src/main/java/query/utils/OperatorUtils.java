package query.utils;

public class OperatorUtils {

    public static double requireFinite(String field, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Field " + field + " has non-finite value: " + value);
        }
        return value;
    }
}
