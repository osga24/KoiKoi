package koikoi.core.event;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 建立與編輯活動時可填寫的欄位。驗證由 {@link Event} 負責。
 *
 * @param imageId 活動圖片；null 表示沒有圖片
 */
public record EventDetails(
        String title,
        String description,
        String location,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int capacity,
        BigDecimal creditHours,
        String imageId) {
}
