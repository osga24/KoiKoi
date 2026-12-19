package koikoi.server.persistence;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.repository.MemberRepository;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;

@Repository
public class JdbcMemberRepository implements MemberRepository {
    private final JdbcClient jdbc;
    /** 設定檔 koikoi.admin-emails 的初始管理員，不寫入資料庫。 */
    private final Set<String> bootstrapAdmins;

    public JdbcMemberRepository(JdbcClient jdbc, @Value("${koikoi.admin-emails:}") String adminEmails) {
        this.jdbc = jdbc;
        this.bootstrapAdmins = Arrays.stream(adminEmails.split(","))
                .map(JdbcMemberRepository::normalize)
                .filter(e -> !e.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean isAdmin(String email) {
        String normalized = normalize(email);
        return bootstrapAdmins.contains(normalized)
                || jdbc.sql("SELECT EXISTS (SELECT 1 FROM admins WHERE email = :email)")
                        .param("email", normalized).query(Boolean.class).single();
    }

    @Override
    public List<Unit> unitsOf(String email) {
        return jdbc.sql("SELECT units.* FROM units JOIN unit_members m ON m.unit_id = units.id"
                + " WHERE m.email = :email ORDER BY units.name")
                .param("email", email)
                .query((rs, n) -> JdbcUnitRepository.mapUnit(rs, ""))
                .list();
    }

    @Override
    public List<UnitMember> membersOf(String unitId) {
        return jdbc.sql("SELECT * FROM unit_members WHERE unit_id = :unitId ORDER BY email")
                .param("unitId", unitId)
                .query((rs, n) -> new UnitMember(rs.getString("unit_id"), rs.getString("email"),
                        rs.getString("granted_by"), JdbcRepository.time(rs, "granted_at")))
                .list();
    }

    @Override
    public boolean exists(String unitId, String email) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM unit_members WHERE unit_id = :unitId AND email = :email)")
                .param("unitId", unitId).param("email", email).query(Boolean.class).single();
    }

    @Override
    public void add(UnitMember member) {
        jdbc.sql("INSERT INTO unit_members (unit_id, email, granted_by, granted_at)"
                + " VALUES (:unitId, :email, :grantedBy, :grantedAt) ON CONFLICT DO NOTHING")
                .param("unitId", member.unitId())
                .param("email", member.email())
                .param("grantedBy", member.grantedBy())
                .param("grantedAt", JdbcRepository.time(member.grantedAt()))
                .update();
    }

    @Override
    public void remove(String unitId, String email) {
        jdbc.sql("DELETE FROM unit_members WHERE unit_id = :unitId AND email = :email")
                .param("unitId", unitId).param("email", email).update();
    }

    private static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
