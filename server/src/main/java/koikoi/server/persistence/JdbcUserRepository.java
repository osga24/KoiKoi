package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.repository.UserRepository;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

@Repository
public class JdbcUserRepository extends JdbcRepository<String, User> implements UserRepository {
    public JdbcUserRepository(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    protected String table() {
        return "users";
    }

    @Override
    protected User mapRow(ResultSet rs) throws SQLException {
        return mapUser(rs, "");
    }

    /** {@code prefix} 給 join 時改過名稱的欄位用（例：報到人員 cb_）。 */
    static User mapUser(ResultSet rs, String prefix) throws SQLException {
        String id = rs.getString(prefix + "id");
        String email = rs.getString(prefix + "email");
        String name = rs.getString(prefix + "name");
        LocalDateTime consentAt = time(rs, prefix + "consent_at");
        LocalDateTime createdAt = time(rs, prefix + "created_at");
        User user = "STUDENT".equals(rs.getString(prefix + "identity"))
                ? new Student(id, email, rs.getString(prefix + "student_id"), name, consentAt, createdAt)
                : new Staff(id, email, name, consentAt, createdAt);
        user.restoreProfile(rs.getString(prefix + "avatar_id"), rs.getString(prefix + "bio"),
                rs.getBoolean(prefix + "public_profile"), rs.getString(prefix + "handle"));
        return user;
    }

    @Override
    protected Map<String, Object> toParams(User user) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", user.getId());
        p.put("email", user.getEmail());
        p.put("name", user.getName());
        p.put("identity", user instanceof Student ? "STUDENT" : "STAFF");
        p.put("student_id", user instanceof Student s ? s.getStudentId() : null);
        p.put("consent_at", time(user.getConsentAt()));
        p.put("created_at", time(user.getCreatedAt()));
        p.put("avatar_id", user.getAvatarId());
        p.put("bio", user.getBio());
        p.put("public_profile", user.isPublicProfile());
        p.put("handle", user.getHandle());
        return p;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return query("SELECT * FROM users WHERE email = :email", Map.of("email", email)).stream().findFirst();
    }

    @Override
    public Optional<User> findByHandle(String handle) {
        return query("SELECT * FROM users WHERE handle = :handle", Map.of("handle", handle)).stream().findFirst();
    }

    @Override
    public String nextId() {
        return randomId('U');
    }
}
