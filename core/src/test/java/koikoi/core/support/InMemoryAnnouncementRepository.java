package koikoi.core.support;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import koikoi.core.announcement.Announcement;
import koikoi.core.repository.AnnouncementRepository;

public class InMemoryAnnouncementRepository implements AnnouncementRepository {
    private final Map<String, Announcement> store = new LinkedHashMap<>();
    private int seq;

    @Override
    public Optional<Announcement> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Announcement> findShownOn(LocalDate today) {
        return store.values().stream()
                .filter(a -> !a.getShowUntil().isBefore(today))
                .sorted(Comparator.comparing(Announcement::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public void save(Announcement announcement) {
        store.put(announcement.getId(), announcement);
    }

    @Override
    public void delete(String id) {
        store.remove(id);
    }

    @Override
    public String nextId() {
        return "A" + ++seq;
    }
}
