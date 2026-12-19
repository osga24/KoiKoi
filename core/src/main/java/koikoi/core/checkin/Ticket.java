package koikoi.core.checkin;

import java.security.SecureRandom;
import java.util.Base64;

import koikoi.core.exception.TicketExpiredException;
import koikoi.core.user.Student;

/** 學生的報到票。{@code ticketId} 是隨機值，不含學號，QR code 被看到也不會洩漏身分。 */
public class Ticket {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String ticketId;
    private final Student owner;
    private long lastUsedStep;

    public Ticket(String ticketId, Student owner, long lastUsedStep) {
        this.ticketId = ticketId;
        this.owner = owner;
        this.lastUsedStep = lastUsedStep;
    }

    /** 發一張新票（128 bit 隨機編號）。 */
    public static Ticket issue(Student owner) {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return new Ticket(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), owner, 0);
    }

    /** 記錄成功使用的時段；同一時段或更早的碼不能再用。 */
    public void markUsed(long step) {
        if (step <= lastUsedStep) {
            throw new TicketExpiredException();
        }
        lastUsedStep = step;
    }

    public String getTicketId() {
        return ticketId;
    }

    public Student getOwner() {
        return owner;
    }

    public long getLastUsedStep() {
        return lastUsedStep;
    }
}
