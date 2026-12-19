package koikoi.server.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.audit.AuditLog;
import koikoi.core.user.User;

@Repository
public class JdbcAuditLog implements AuditLog {
    private final JdbcClient jdbc;

    public JdbcAuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(User actor, String action, String target, String detail) {
        jdbc.sql("INSERT INTO audit_log (time, actor, action, target, detail)"
                + " VALUES (now(), :actor, :action, :target, :detail)")
                .param("actor", actor.getId())
                .param("action", action)
                .param("target", target)
                .param("detail", detail)
                .update();
    }
}
