package koikoi.server.mail;

import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import koikoi.core.auth.MailSender;
import koikoi.core.exception.DeliveryException;

/** 透過 SMTP 寄信：純文字與 HTML 兩個版本放在同一封（multipart/alternative），信箱軟體挑能顯示的。 */
public class SmtpMailSender implements MailSender {
    private final JavaMailSender mail;
    private final String from;

    public SmtpMailSender(JavaMailSender mail, String from) {
        this.mail = mail;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        MimeMessage message = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            if (from != null && !from.isBlank()) {
                helper.setFrom(from);
            }
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
            mail.send(message);
        } catch (MailException | MessagingException e) {
            throw new DeliveryException("信件寄送失敗，請稍後再試", e);
        }
    }
}
