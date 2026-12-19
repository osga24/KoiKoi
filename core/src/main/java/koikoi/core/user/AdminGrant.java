package koikoi.core.user;

import java.time.LocalDateTime;

/** 管理員指派紀錄（以信箱為準，可早於首次登入）。 */
public record AdminGrant(String email, String grantedBy, LocalDateTime grantedAt) {
}
