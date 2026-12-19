package koikoi.core.exception;

public class DataAccessException extends KoiKoiException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }

    public DataAccessException(String message) {
        super(message);
    }
}
