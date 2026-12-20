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

import koikoi.core.event.CoverLayout;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventDetails;
import koikoi.core.repository.EventRepository;
import koikoi.core.user.Student;

@Repository
public class JdbcEventRepository extends JdbcRepository<String, Event> implements EventRepository {
    /** 活動欄位加上單位（unit_ 開頭）與統計數字；報名紀錄另外載入。 */
    static final String COLUMNS = "events.*, " + JdbcUnitRepository.JOINED_COLUMNS + ","
            + " (SELECT count(*) FROM registrations r WHERE r.event_id = events.id AND r.status = 'REGISTERED')"
            + " AS registered_count,"
            + " (SELECT count(*) FROM registrations r WHERE r.event_id = events.id AND r.checked_in_at IS NOT NULL)"
            + " AS checked_in_count";

    public JdbcEventRepository(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    protected String table() {
        return "events";
    }

    @Override
    protected String select() {
        return "SELECT " + COLUMNS + " FROM events JOIN units ON units.id = events.unit_id";
    }

    @Override
    protected Event mapRow(ResultSet rs) throws SQLException {
        return mapEvent(rs);
    }

    static Event mapEvent(ResultSet rs) throws SQLException {
        EventDetails details = new EventDetails(rs.getString("title"), rs.getString("description"),
                rs.getString("location"), time(rs, "start_time"), time(rs, "end_time"),
                rs.getInt("capacity"), rs.getBigDecimal("credit_hours"), rs.getString("image_id"),
                rs.getString("banner_id"), rs.getString("cover_color"),
                CoverLayout.valueOf(rs.getString("cover_layout")), rs.getString("invite_code"),
                EventCategory.valueOf(rs.getString("category")));
        return new Event(rs.getString("id"), JdbcUnitRepository.mapUnit(rs, "unit_"), details,
                rs.getBoolean("cancelled"), rs.getString("created_by"), time(rs, "created_at"),
                time(rs, "updated_at"), rs.getInt("registered_count"), rs.getInt("checked_in_count"));
    }

    @Override
    protected Map<String, Object> toParams(Event event) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", event.getId());
        p.put("unit_id", event.getUnit().getId());
        p.put("title", event.getTitle());
        p.put("description", event.getDescription());
        p.put("location", event.getLocation());
        p.put("start_time", time(event.getStartTime()));
        p.put("end_time", time(event.getEndTime()));
        p.put("capacity", event.getCapacity());
        p.put("credit_hours", event.getCreditHours());
        p.put("image_id", event.getImageId());
        p.put("banner_id", event.getBannerId());
        p.put("cover_color", event.getCoverColor());
        p.put("cover_layout", event.getCoverLayout().name());
        p.put("invite_code", event.getInviteCode());
        p.put("category", event.getCategory().name());
        p.put("cancelled", event.isCancelled());
        p.put("created_by", event.getCreatedBy());
        p.put("created_at", time(event.getCreatedAt()));
        p.put("updated_at", time(event.getUpdatedAt()));
        return p;
    }

    @Override
    public String nextId() {
        return jdbc.sql("SELECT 'E' || nextval('event_id_seq')").query(String.class).single();
    }

    @Override
    public Optional<Event> findForUpdate(String id) {
        Optional<Event> found = query(select() + " WHERE events.id = :id FOR UPDATE OF events", Map.of("id", id))
                .stream().findFirst();
        found.ifPresent(event -> event.attachRegistrations(jdbc.sql("SELECT registrations.*, users.*, "
                + JdbcRegistrationRepository.CHECKED_IN_BY_COLUMNS
                + " FROM registrations JOIN users ON users.id = registrations.user_id"
                + JdbcRegistrationRepository.CHECKED_IN_BY_JOIN
                + " WHERE registrations.event_id = :id")
                .param("id", id)
                .query((rs, n) -> JdbcRegistrationRepository.mapRegistration(rs, event,
                        (Student) JdbcUserRepository.mapUser(rs, "")))
                .list()));
        return found;
    }

    @Override
    public List<Event> findUpcoming(LocalDateTime now) {
        return query(select() + " WHERE NOT events.cancelled AND events.end_time > :now"
                + " ORDER BY events.start_time, events.id", Map.of("now", time(now)));
    }

    @Override
    public List<Event> findByUnit(String unitId) {
        return query(select() + " WHERE events.unit_id = :unitId ORDER BY events.start_time, events.id",
                Map.of("unitId", unitId));
    }
}
