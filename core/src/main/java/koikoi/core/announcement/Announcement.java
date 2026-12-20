package koikoi.core.announcement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

import koikoi.core.exception.ValidationException;
import koikoi.core.unit.Unit;

/** 單位公告：顯示在首頁，到 {@code showUntil} 當天結束為止。發布後不能修改，只能刪除重發。 */
public class Announcement {
    /** 最多顯示幾天，避免過期的公告一直佔著首頁。 */
    public static final int MAX_DAYS = 60;

    private final String id;
    private final Unit unit;
    private final String title;
    private final String body;
    private final LocalDate showUntil;
    private final String createdBy;
    private final LocalDateTime createdAt;

    /** 從儲存載入用，不做驗證。 */
    public Announcement(String id, Unit unit, String title, String body, LocalDate showUntil, String createdBy,
            LocalDateTime createdAt) {
        this.id = id;
        this.unit = unit;
        this.title = title;
        this.body = body;
        this.showUntil = showUntil;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    /** 發布新公告；欄位不合法時丟出 {@link ValidationException}。 */
    public static Announcement post(String id, Unit unit, String title, String body, LocalDate showUntil,
            String createdBy, LocalDateTime now) {
        if (!unit.isActive()) {
            throw new ValidationException("單位已停用，不能發布公告");
        }
        if (title == null || title.isBlank() || length(title.strip()) > 40) {
            throw new ValidationException("標題必填，40 字以內");
        }
        String b = body == null ? "" : body.strip();
        if (length(b) > 300) {
            throw new ValidationException("內容需在 300 字以內");
        }
        LocalDate today = now.toLocalDate();
        if (showUntil == null || showUntil.isBefore(today) || showUntil.isAfter(today.plusDays(MAX_DAYS))) {
            throw new ValidationException("顯示期限需在今天起 " + MAX_DAYS + " 天內");
        }
        return new Announcement(id, unit, title.strip(), b, showUntil, createdBy, now);
    }

    /** 期限還沒過、單位也沒停用。 */
    public boolean isShownOn(LocalDate today) {
        return !showUntil.isBefore(today) && unit.isActive();
    }

    private static int length(String s) {
        return s.codePointCount(0, s.length());
    }

    public String getId() {
        return id;
    }

    public Unit getUnit() {
        return unit;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public LocalDate getShowUntil() {
        return showUntil;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Announcement a && id.equals(a.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
