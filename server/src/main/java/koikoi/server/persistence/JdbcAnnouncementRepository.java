package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.announcement.Announcement;
import koikoi.core.repository.AnnouncementRepository;

@Repository
public class JdbcAnnouncementRepository extends JdbcRepository<String, Announcement>
        implements AnnouncementRepository {
    public JdbcAnnouncementRepository(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    protected String table() {
        return "announcements";
    }

    @Override
    protected String select() {
        return "SELECT announcements.*, " + JdbcUnitRepository.JOINED_COLUMNS
                + " FROM announcements JOIN units ON units.id = announcements.unit_id";
    }

    @Override
    protected Announcement mapRow(ResultSet rs) throws SQLException {
        return new Announcement(rs.getString("id"), JdbcUnitRepository.mapUnit(rs, "unit_"), rs.getString("title"),
                rs.getString("body"), rs.getObject("show_until", LocalDate.class), rs.getString("created_by"),
                time(rs, "created_at"));
    }

    @Override
    protected Map<String, Object> toParams(Announcement a) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", a.getId());
        p.put("unit_id", a.getUnit().getId());
        p.put("title", a.getTitle());
        p.put("body", a.getBody());
        p.put("show_until", a.getShowUntil());
        p.put("created_by", a.getCreatedBy());
        p.put("created_at", time(a.getCreatedAt()));
        return p;
    }

    @Override
    public String nextId() {
        return jdbc.sql("SELECT 'A' || nextval('announcement_id_seq')").query(String.class).single();
    }

    @Override
    public List<Announcement> findShownOn(LocalDate today) {
        return query(select() + " WHERE announcements.show_until >= :today"
                + " ORDER BY announcements.created_at DESC, announcements.id DESC", Map.of("today", today));
    }
}
