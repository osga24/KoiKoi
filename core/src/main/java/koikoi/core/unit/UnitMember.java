package koikoi.core.unit;

import java.time.LocalDateTime;

/** 單位主辦者指派紀錄（以信箱為準，可早於首次登入）。 */
public record UnitMember(String unitId, String email, String grantedBy, LocalDateTime grantedAt) {
}
