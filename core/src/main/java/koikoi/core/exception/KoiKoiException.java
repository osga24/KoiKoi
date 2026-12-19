package koikoi.core.exception;

/** 所有業務例外的根類別；訊息為可直接顯示給使用者的中文。 */
public class KoiKoiException extends RuntimeException {
    public KoiKoiException(String message) {
        super(message);
    }

    public KoiKoiException(String message, Throwable cause) {
        super(message, cause);
    }
}
