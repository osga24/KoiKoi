package koikoi.core.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import koikoi.core.checkin.Ticket;
import koikoi.core.repository.TicketRepository;
import koikoi.core.user.Student;

/** 存取都用複本，像資料庫一樣：改了物件不等於寫進儲存。 */
public class InMemoryTicketRepository implements TicketRepository {
    private final Map<String, Ticket> store = new LinkedHashMap<>();

    @Override
    public Optional<Ticket> findById(String id) {
        return Optional.ofNullable(store.get(id)).map(InMemoryTicketRepository::copy);
    }

    @Override
    public Optional<Ticket> findByOwner(Student owner) {
        return store.values().stream().filter(t -> t.getOwner().equals(owner)).findFirst()
                .map(InMemoryTicketRepository::copy);
    }

    @Override
    public boolean markUsed(Ticket ticket, long step) {
        Ticket stored = store.get(ticket.getTicketId());
        if (stored == null || step <= stored.getLastUsedStep()) {
            return false;
        }
        store.put(stored.getTicketId(), new Ticket(stored.getTicketId(), stored.getOwner(), step));
        return true;
    }

    @Override
    public void save(Ticket ticket) {
        store.put(ticket.getTicketId(), copy(ticket));
    }

    @Override
    public void delete(String id) {
        store.remove(id);
    }

    private static Ticket copy(Ticket t) {
        return new Ticket(t.getTicketId(), t.getOwner(), t.getLastUsedStep());
    }
}
