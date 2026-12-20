package koikoi.core.auth;

/** 開發模式：不寄信，把內容印在 log。 */
public class LogMailSender implements MailSender {
    private static final System.Logger LOG = System.getLogger(LogMailSender.class.getName());

    @Override
    public void send(String to, String subject, String text, String html) {
        LOG.log(System.Logger.Level.INFO, "[mail to {0}] {1}\n{2}", to, subject, text);
    }
}
