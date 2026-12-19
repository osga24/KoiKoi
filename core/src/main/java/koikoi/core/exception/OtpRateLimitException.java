package koikoi.core.exception;

public class OtpRateLimitException extends AuthException {
    public OtpRateLimitException(String message) {
        super(message);
    }
}
