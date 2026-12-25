package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.profile.Certificate;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.user.Student;

/**
 * 報名紀錄以 (event_id, user_id) 為鍵，載入時一定跟著活動或學生，
 * 所以不繼承 {@link JdbcRepository}，只共用它的 upsert 與時間轉換。
 */
@Repository
public class JdbcRegistrationRepository implements RegistrationRepository {
    /** 報到人員以 cb_ 開頭的欄位帶出。 */
    static final String CHECKED_IN_BY_COLUMNS = "cb.id AS cb_id, cb.email AS cb_email, cb.name AS cb_name,"
            + " cb.identity AS cb_identity, cb.student_id AS cb_student_id, cb.consent_at AS cb_consent_at,"
            + " cb.created_at AS cb_created_at, cb.avatar_id AS cb_avatar_id, cb.bio AS cb_bio,"
            + " cb.public_profile AS cb_public_profile, cb.handle AS cb_handle";
    static final String CHECKED_IN_BY_JOIN = " LEFT JOIN users cb ON cb.id = registrations.checked_in_by";

    private final JdbcClient jdbc;

    public JdbcRegistrationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    static Registration mapRegistration(ResultSet rs, Event event, Student student) throws SQLException {
        String checkInType = rs.getString("check_in_type");
        return new Registration(event, student, RegistrationStatus.valueOf(rs.getString("status")),
                JdbcRepository.time(rs, "registered_at"), JdbcRepository.time(rs, "cancelled_at"),
                JdbcRepository.time(rs, "checked_in_at"), checkInType == null ? null : CheckInType.valueOf(checkInType),
                rs.getString("checked_in_by") == null ? null : JdbcUserRepository.mapUser(rs, "cb_"));
    }

    @Override
    public void save(Registration registration) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("event_id", registration.getEvent().getId());
        p.put("user_id", registration.getStudent().getId());
        p.put("status", registration.getStatus().name());
        p.put("registered_at", JdbcRepository.time(registration.getRegisteredAt()));
        p.put("cancelled_at", JdbcRepository.time(registration.getCancelledAt()));
        p.put("checked_in_at", JdbcRepository.time(registration.getCheckedInAt()));
        p.put("check_in_type", registration.getCheckInType() == null ? null : registration.getCheckInType().name());
        p.put("checked_in_by", registration.getCheckedInBy() == null ? null : registration.getCheckedInBy().getId());
        JdbcRepository.upsert(jdbc, "registrations", List.of("event_id", "user_id"), p);
    }

    @Override
    public boolean markCheckedIn(Registration registration) {
        return jdbc.sql("UPDATE registrations SET checked_in_at = :at, check_in_type = :type, checked_in_by = :by"
                + " WHERE event_id = :eventId AND user_id = :userId AND checked_in_at IS NULL")
                .param("at", JdbcRepository.time(registration.getCheckedInAt()))
                .param("type", registration.getCheckInType().name())
                .param("by", registration.getCheckedInBy().getId())
                .param("eventId", registration.getEvent().getId())
                .param("userId", registration.getStudent().getId())
                .update() == 1;
    }

    @Override
    public List<Registration> findByStudent(Student student) {
        return jdbc.sql("SELECT registrations.*, " + JdbcEventRepository.COLUMNS + ", " + CHECKED_IN_BY_COLUMNS
                + " FROM registrations JOIN events ON events.id = registrations.event_id"
                + " JOIN units ON units.id = events.unit_id" + CHECKED_IN_BY_JOIN
                + " WHERE registrations.user_id = :userId ORDER BY events.start_time, events.id")
                .param("userId", student.getId())
                .query((rs, n) -> mapRegistration(rs, JdbcEventRepository.mapEvent(rs), student))
                .list();
    }

    /** 兩個人同時按也只會留下第一張：已經有驗證碼就不覆寫。 */
    @Override
    public Certificate issueCertificate(Registration registration, LocalDateTime now) {
        return jdbc.sql("UPDATE registrations SET certificate_code = COALESCE(certificate_code, :code),"
                + " certificate_issued_at = COALESCE(certificate_issued_at, :now)"
                + " WHERE event_id = :eventId AND user_id = :userId"
                + " RETURNING event_id, user_id, certificate_code, certificate_issued_at")
                .param("code", JdbcRepository.randomId('C'))
                .param("now", JdbcRepository.time(now))
                .param("eventId", registration.getEvent().getId())
                .param("userId", registration.getStudent().getId())
                .query((rs, n) -> mapCertificate(rs))
                .single();
    }

    @Override
    public Optional<Certificate> findCertificate(String code) {
        return jdbc.sql("SELECT event_id, user_id, certificate_code, certificate_issued_at FROM registrations"
                + " WHERE certificate_code = :code")
                .param("code", code)
                .query((rs, n) -> mapCertificate(rs))
                .optional();
    }

    private static Certificate mapCertificate(ResultSet rs) throws SQLException {
        return new Certificate(rs.getString("certificate_code"), rs.getString("event_id"), rs.getString("user_id"),
                JdbcRepository.time(rs, "certificate_issued_at"));
    }
}
