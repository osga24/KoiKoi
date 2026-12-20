package koikoi.core.event;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 建立與編輯活動時可填寫的欄位。驗證由 {@link Event} 負責。
 *
 * @param imageId     活動圖片；null 表示沒有圖片
 * @param bannerId    活動頁橫幅；null 表示沒有橫幅
 * @param coverColor  自動封面的背景色 #RRGGBB；null 或空白表示用單位代表色
 * @param coverLayout 自動封面的版型；null 表示 {@link CoverLayout#SPLIT}
 * @param inviteCode  私人活動的邀請碼；null 或空白表示公開活動
 * @param category    活動分類；null 表示 {@link EventCategory#OTHER}
 */
public record EventDetails(
        String title,
        String description,
        String location,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int capacity,
        BigDecimal creditHours,
        String imageId,
        String bannerId,
        String coverColor,
        CoverLayout coverLayout,
        String inviteCode,
        EventCategory category) {
}
