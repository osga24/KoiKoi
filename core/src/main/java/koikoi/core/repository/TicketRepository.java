package koikoi.core.repository;

import java.util.Optional;

import koikoi.core.checkin.Ticket;
import koikoi.core.user.Student;

public interface TicketRepository extends Repository<String, Ticket> {
    Optional<Ticket> findByOwner(Student owner);

    /** 只在 {@code step} 大於上次使用的時段時更新；回傳 false 表示這個時段已經用過。 */
    boolean markUsed(Ticket ticket, long step);
}
