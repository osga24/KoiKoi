package koikoi.core.profile;

import java.time.LocalDateTime;

/**
 * 一位學生在一場活動的參與證明；{@code code} 是隨機產生的驗證碼，猜不到也看不出是誰。
 *
 * @param issuedAt 第一次取得的時間
 */
public record Certificate(String code, String eventId, String userId, LocalDateTime issuedAt) {
}
