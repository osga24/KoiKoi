package koikoi.core.support;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import koikoi.core.event.Event;
import koikoi.core.repository.EventRepository;

/** 保存同一個 Event 物件；findForUpdate 時從報名儲存重新載入報名紀錄。 */
public class InMemoryEventRepository implements EventRepository {
    private final Map<String, Event> store = new LinkedHashMap<>();
    private final InMemoryRegistrationRepository registrations;
    private int seq;

    public InMemoryEventRepository(InMemoryRegistrationRepository registrations) {
        this.registrations = registrations;
    }

    @Override
    public Optional<Event> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public Optional<Event> findForUpdate(String id) {
        Optional<Event> event = findById(id);
        event.ifPresent(e -> e.attachRegistrations(registrations.findByEvent(id)));
        return event;
    }

    @Override
    public List<Event> findUpcoming(LocalDateTime now) {
        return store.values().stream()
                .filter(e -> !e.isCancelled() && now.isBefore(e.getEndTime()))
                .sorted(Comparator.comparing(Event::getStartTime))
                .toList();
    }

    @Override
    public List<Event> findByUnit(String unitId) {
        return store.values().stream()
                .filter(e -> e.getUnit().getId().equals(unitId))
                .sorted(Comparator.comparing(Event::getStartTime))
                .toList();
    }

    @Override
    public void save(Event event) {
        store.put(event.getId(), event);
    }

    @Override
    public void delete(String id) {
        store.remove(id);
    }

    @Override
    public String nextId() {
        return "E" + ++seq;
    }
}
