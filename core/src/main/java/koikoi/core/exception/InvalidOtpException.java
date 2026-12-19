package koikoi.core.exception;

public class InvalidOtpException extends AuthException {
    public InvalidOtpException() {
        super("驗證碼錯誤或已過期");
    }

    public InvalidOtpException(String message) {
        super(message);
    }
}
