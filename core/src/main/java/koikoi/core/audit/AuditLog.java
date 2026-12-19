package koikoi.core.audit;

import koikoi.core.user.User;

/** 稽核紀錄：只新增，不提供修改與刪除。 */
public interface AuditLog {
    void append(User actor, String action, String target, String detail);
}
