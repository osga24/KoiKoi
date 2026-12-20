package koikoi.core.support;

import java.util.ArrayList;
import java.util.List;

import koikoi.core.auth.MailSender;

public class RecordingMailSender implements MailSender {
    public record Mail(String to, String subject, String body, String html) {
    }

    public final List<Mail> sent = new ArrayList<>();

    @Override
    public void send(String to, String subject, String text, String html) {
        sent.add(new Mail(to, subject, text, html));
    }

    /** 最後一封信裡的 6 碼驗證碼。 */
    public String lastCode() {
        return sent.getLast().body().replaceAll("(?s).*?([0-9A-Z]{6}).*", "$1");
    }
}
