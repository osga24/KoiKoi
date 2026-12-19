package koikoi.core.exception;

public class EmailNotAllowedException extends AuthException {
    public EmailNotAllowedException(String message) {
        super(message);
    }
}
