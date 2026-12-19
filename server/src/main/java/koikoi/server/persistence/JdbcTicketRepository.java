package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.checkin.Ticket;
import koikoi.core.repository.TicketRepository;
import koikoi.core.user.Student;

@Repository
public class JdbcTicketRepository extends JdbcRepository<String, Ticket> implements TicketRepository {
    public JdbcTicketRepository(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    protected String table() {
        return "tickets";
    }

    @Override
    protected String idColumn() {
        return "ticket_id";
    }

    @Override
    protected String select() {
        return "SELECT tickets.*, users.* FROM tickets JOIN users ON users.id = tickets.user_id";
    }

    @Override
    protected Ticket mapRow(ResultSet rs) throws SQLException {
        return new Ticket(rs.getString("ticket_id"), (Student) JdbcUserRepository.mapUser(rs, ""),
                rs.getLong("last_used_step"));
    }

    @Override
    protected Map<String, Object> toParams(Ticket ticket) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("ticket_id", ticket.getTicketId());
        p.put("user_id", ticket.getOwner().getId());
        p.put("last_used_step", ticket.getLastUsedStep());
        return p;
    }

    @Override
    public Optional<Ticket> findByOwner(Student owner) {
        return jdbc.sql("SELECT * FROM tickets WHERE user_id = :userId")
                .param("userId", owner.getId())
                .query((rs, n) -> new Ticket(rs.getString("ticket_id"), owner, rs.getLong("last_used_step")))
                .optional();
    }

    @Override
    public boolean markUsed(Ticket ticket, long step) {
        return jdbc.sql("UPDATE tickets SET last_used_step = :step WHERE ticket_id = :id AND last_used_step < :step")
                .param("step", step)
                .param("id", ticket.getTicketId())
                .update() == 1;
    }
}
