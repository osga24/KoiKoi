package koikoi.core.auth;

/** 寄信介面；失敗時丟出 {@link koikoi.core.exception.DeliveryException}。 */
public interface MailSender {
    /** {@code text} 給不顯示 HTML 的信箱軟體看，內容要和 {@code html} 一樣完整。 */
    void send(String to, String subject, String text, String html);
}
