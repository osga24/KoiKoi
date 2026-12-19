package koikoi.core.support;

import java.util.ArrayList;
import java.util.List;

import koikoi.core.auth.MailSender;

public class RecordingMailSender implements MailSender {
    public record Mail(String to, String subject, String body) {
    }

    public final List<Mail> sent = new ArrayList<>();

    @Override
    public void send(String to, String subject, String body) {
        sent.add(new Mail(to, subject, body));
    }

    /** 最後一封信裡的 6 位數驗證碼。 */
    public String lastCode() {
        return sent.getLast().body().replaceAll("(?s).*?(\\d{6}).*", "$1");
    }
}
