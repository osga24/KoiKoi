package koikoi.core.support;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;

public class InMemoryUnitRepository implements UnitRepository {
    private final Map<String, Unit> store = new LinkedHashMap<>();
    private int seq;

    @Override
    public Optional<Unit> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Unit> findAll() {
        return store.values().stream().sorted(Comparator.comparing(Unit::getName)).toList();
    }

    @Override
    public Optional<Unit> findByName(String name) {
        return store.values().stream().filter(u -> u.getName().equals(name)).findFirst();
    }

    @Override
    public void save(Unit unit) {
        store.put(unit.getId(), unit);
    }

    @Override
    public void delete(String id) {
        store.remove(id);
    }

    @Override
    public String nextId() {
        return "D" + ++seq;
    }
}
