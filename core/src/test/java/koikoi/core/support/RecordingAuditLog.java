package koikoi.core.support;

import java.util.ArrayList;
import java.util.List;

import koikoi.core.audit.AuditLog;
import koikoi.core.user.User;

public class RecordingAuditLog implements AuditLog {
    public record Entry(User actor, String action, String target, String detail) {
    }

    public final List<Entry> entries = new ArrayList<>();

    @Override
    public void append(User actor, String action, String target, String detail) {
        entries.add(new Entry(actor, action, target, detail));
    }
}
