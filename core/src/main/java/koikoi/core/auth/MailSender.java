package koikoi.core.auth;

/** 寄信介面；失敗時丟出 {@link koikoi.core.exception.DeliveryException}。 */
public interface MailSender {
    void send(String to, String subject, String body);
}
