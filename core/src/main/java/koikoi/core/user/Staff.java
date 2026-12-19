package koikoi.core.user;

import java.time.LocalDateTime;

/** 教職員或單位公務信箱：只有被指派為管理員或主辦者時可以登入，不能報名。 */
public class Staff extends User {
    public Staff(String id, String email, String name, LocalDateTime consentAt, LocalDateTime createdAt) {
        super(id, email, name, consentAt, createdAt);
    }

    @Override
    public boolean canRegister() {
        return false;
    }
}
