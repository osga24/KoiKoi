package koikoi.core.support;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import koikoi.core.event.Registration;
import koikoi.core.profile.Certificate;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.user.Student;

/** 報到狀態另外記一份，模擬資料庫的條件式 UPDATE（物件已改過，儲存還沒）。 */
public class InMemoryRegistrationRepository implements RegistrationRepository {
    private final Map<String, Registration> store = new LinkedHashMap<>();
    private final Set<String> checkedIn = new HashSet<>();
    private final Map<String, Certificate> certificates = new LinkedHashMap<>();

    @Override
    public void save(Registration r) {
        store.put(key(r), r);
        if (r.isCheckedIn()) {
            checkedIn.add(key(r));
        } else {
            checkedIn.remove(key(r));
        }
    }

    @Override
    public boolean markCheckedIn(Registration r) {
        return store.containsKey(key(r)) && checkedIn.add(key(r));
    }

    @Override
    public List<Registration> findByStudent(Student student) {
        return store.values().stream().filter(r -> r.getStudent().equals(student)).toList();
    }

    @Override
    public Certificate issueCertificate(Registration r, LocalDateTime now) {
        return certificates.computeIfAbsent(key(r), k -> new Certificate(UUID.randomUUID().toString(),
                r.getEvent().getId(), r.getStudent().getId(), now));
    }

    @Override
    public Optional<Certificate> findCertificate(String code) {
        return certificates.values().stream().filter(c -> c.code().equals(code)).findFirst();
    }

    public List<Registration> findByEvent(String eventId) {
        return store.values().stream().filter(r -> r.getEvent().getId().equals(eventId)).toList();
    }

    public boolean isCheckedInStored(Registration r) {
        return checkedIn.contains(key(r));
    }

    private static String key(Registration r) {
        return r.getEvent().getId() + "/" + r.getStudent().getId();
    }
}
