package koikoi.server.mail;

import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import koikoi.core.auth.MailSender;
import koikoi.core.exception.DeliveryException;

/** 透過 SMTP 寄信。 */
public class SmtpMailSender implements MailSender {
    private final JavaMailSender mail;
    private final String from;

    public SmtpMailSender(JavaMailSender mail, String from) {
        this.mail = mail;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        if (from != null && !from.isBlank()) {
            message.setFrom(from);
        }
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        try {
            mail.send(message);
        } catch (MailException e) {
            throw new DeliveryException("信件寄送失敗，請稍後再試", e);
        }
    }
}
