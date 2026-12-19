package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;

import koikoi.core.repository.Repository;

/**
 * 以 {@link JdbcClient} 實作 {@link Repository} 的共同流程（Template Method）：
 * 子類別只提供資料表、欄位與物件的對應，查詢、新增或更新、刪除由這裡完成。
 */
public abstract class JdbcRepository<K, T> implements Repository<K, T> {
    /** 資料庫存 timestamptz，core 以台北時間的 LocalDateTime 計算。 */
    static final ZoneId ZONE = ZoneId.of("Asia/Taipei");

    protected final JdbcClient jdbc;

    protected JdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    protected abstract String table();

    protected abstract T mapRow(ResultSet rs) throws SQLException;

    /** 欄位名稱對應的值，包含主鍵。 */
    protected abstract Map<String, Object> toParams(T item);

    protected String idColumn() {
        return "id";
    }

    /** 需要 join 其他資料表時覆寫；條件會接在後面。 */
    protected String select() {
        return "SELECT * FROM " + table();
    }

    @Override
    public Optional<T> findById(K id) {
        return query(select() + " WHERE " + table() + "." + idColumn() + " = :id", Map.of("id", id))
                .stream().findFirst();
    }

    @Override
    public void save(T item) {
        upsert(jdbc, table(), List.of(idColumn()), toParams(item));
    }

    @Override
    public void delete(K id) {
        jdbc.sql("DELETE FROM " + table() + " WHERE " + idColumn() + " = :id").param("id", id).update();
    }

    protected List<T> query(String sql, Map<String, ?> params) {
        return jdbc.sql(sql).params(params).query((rs, n) -> mapRow(rs)).list();
    }

    /** INSERT ... ON CONFLICT (主鍵) DO UPDATE，欄位取自 params。 */
    static void upsert(JdbcClient jdbc, String table, List<String> keys, Map<String, ?> params) {
        String columns = String.join(", ", params.keySet());
        String values = params.keySet().stream().map(c -> ":" + c).collect(Collectors.joining(", "));
        String updates = params.keySet().stream().filter(c -> !keys.contains(c))
                .map(c -> c + " = EXCLUDED." + c).collect(Collectors.joining(", "));
        jdbc.sql("INSERT INTO " + table + " (" + columns + ") VALUES (" + values + ") ON CONFLICT ("
                + String.join(", ", keys) + ") " + (updates.isEmpty() ? "DO NOTHING" : "DO UPDATE SET " + updates))
                .params(params)
                .update();
    }

    static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.atZoneSameInstant(ZONE).toLocalDateTime();
    }

    static OffsetDateTime time(LocalDateTime t) {
        return t == null ? null : t.atZone(ZONE).toOffsetDateTime();
    }
}
