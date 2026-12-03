package usecase.common;

/**
 * Thrown when a target query does not finish within its maximum wait time.
 */
public class QueryTimeoutException extends IllegalStateException {

    public QueryTimeoutException(String message) {
        super(message);
    }
}
