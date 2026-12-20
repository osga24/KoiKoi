package koikoi.core.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import koikoi.core.repository.UserRepository;
import koikoi.core.user.User;

public class InMemoryUserRepository implements UserRepository {
    public final Map<String, User> store = new LinkedHashMap<>();
    private int seq;

    @Override
    public Optional<User> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return store.values().stream().filter(u -> u.getEmail().equals(email)).findFirst();
    }

    @Override
    public Optional<User> findByHandle(String handle) {
        return store.values().stream().filter(u -> handle.equals(u.getHandle())).findFirst();
    }

    @Override
    public void save(User user) {
        store.put(user.getId(), user);
    }

    @Override
    public void delete(String id) {
        store.remove(id);
    }

    @Override
    public String nextId() {
        return "U" + ++seq;
    }
}
