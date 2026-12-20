package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;

@Repository
public class JdbcUnitRepository extends JdbcRepository<String, Unit> implements UnitRepository {
    /** join units 時改名為 unit_ 開頭的欄位，配合 {@code mapUnit(rs, "unit_")}；unit_id 由主表提供。 */
    static final String JOINED_COLUMNS = "units.name AS unit_name, units.type AS unit_type,"
            + " units.description AS unit_description, units.color AS unit_color, units.active AS unit_active,"
            + " units.created_at AS unit_created_at";

    public JdbcUnitRepository(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    protected String table() {
        return "units";
    }

    @Override
    protected Unit mapRow(ResultSet rs) throws SQLException {
        return mapUnit(rs, "");
    }

    /** {@code prefix} 給 join 時改過名稱的欄位用（例：活動的 unit_）。 */
    static Unit mapUnit(ResultSet rs, String prefix) throws SQLException {
        return new Unit(rs.getString(prefix + "id"), rs.getString(prefix + "name"),
                UnitType.valueOf(rs.getString(prefix + "type")), rs.getString(prefix + "description"),
                rs.getString(prefix + "color"), rs.getBoolean(prefix + "active"), time(rs, prefix + "created_at"));
    }

    @Override
    protected Map<String, Object> toParams(Unit unit) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", unit.getId());
        p.put("name", unit.getName());
        p.put("type", unit.getType().name());
        p.put("description", unit.getDescription());
        p.put("color", unit.getColor());
        p.put("active", unit.isActive());
        p.put("created_at", time(unit.getCreatedAt()));
        return p;
    }

    @Override
    public List<Unit> findAll() {
        return query("SELECT * FROM units ORDER BY name", Map.of());
    }

    @Override
    public Optional<Unit> findByName(String name) {
        return query("SELECT * FROM units WHERE name = :name", Map.of("name", name)).stream().findFirst();
    }

    @Override
    public String nextId() {
        return jdbc.sql("SELECT 'G' || nextval('unit_id_seq')").query(String.class).single();
    }
}
