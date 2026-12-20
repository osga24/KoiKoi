package koikoi.core.event;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import koikoi.core.exception.AlreadyRegisteredException;
import koikoi.core.exception.EventClosedException;
import koikoi.core.exception.EventFullException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.RegistrationException;
import koikoi.core.exception.ValidationException;
import koikoi.core.unit.Unit;
import koikoi.core.user.Student;

/**
 * 活動。報名、取消與額滿檢查都在這裡。
 * 列表只載入統計數字；報名、報到時才由 {@link #attachRegistrations} 載入全部報名紀錄。
 */
public class Event implements Registerable {
    /** 開始前多久開放報到。 */
    public static final Duration CHECK_IN_LEAD = Duration.ofMinutes(60);
    /** 結束後多久內可以手動補登或撤銷報到。 */
    public static final Duration MANUAL_GRACE = Duration.ofDays(7);

    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal MAX_HOURS = new BigDecimal("24");

    private final String id;
    private final Unit unit;
    private String title;
    private String description;
    private String location;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private int capacity;
    private BigDecimal creditHours;
    private String imageId;
    private String bannerId;
    /** null 表示用單位代表色。 */
    private String coverColor;
    private CoverLayout coverLayout;
    /** null 表示公開活動。 */
    private String inviteCode;
    private EventCategory category;
    private boolean cancelled;
    private final String createdBy;
    private final LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private final int storedRegisteredCount;
    private final int storedCheckedInCount;
    /** null 表示尚未載入。 */
    private List<Registration> registrations;

    /** 從儲存載入用，不做驗證。 */
    public Event(String id, Unit unit, EventDetails details, boolean cancelled,
            String createdBy, LocalDateTime createdAt, LocalDateTime updatedAt,
            int registeredCount, int checkedInCount) {
        this.id = id;
        this.unit = unit;
        this.cancelled = cancelled;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.storedRegisteredCount = registeredCount;
        this.storedCheckedInCount = checkedInCount;
        apply(details);
    }

    /** 建立新活動；欄位不合法時丟出 {@link ValidationException}。 */
    public static Event create(String id, Unit unit, EventDetails details, String createdBy, LocalDateTime now) {
        if (!unit.isActive()) {
            throw new ValidationException("單位已停用，不能建立活動");
        }
        validate(details, now, 0);
        Event event = new Event(id, unit, details, false, createdBy, now, now, 0, 0);
        event.attachRegistrations(List.of());
        return event;
    }

    public void edit(EventDetails details, LocalDateTime now) {
        requireNotStarted(now);
        validate(details, now, registeredCount());
        apply(details);
        updatedAt = now;
    }

    /** 主辦者取消活動；報名紀錄保留。 */
    public void markCancelled(LocalDateTime now) {
        requireNotStarted(now);
        cancelled = true;
        updatedAt = now;
    }

    public EventStatus statusAt(LocalDateTime now) {
        if (cancelled) {
            return EventStatus.CANCELLED;
        }
        if (!now.isBefore(endTime)) {
            return EventStatus.ENDED;
        }
        if (!now.isBefore(startTime)) {
            return EventStatus.ONGOING;
        }
        return isFull() ? EventStatus.FULL : EventStatus.OPEN;
    }

    /** 掃描報到：開始前 60 分鐘至結束。 */
    public boolean isCheckInOpen(LocalDateTime now) {
        return !cancelled && !now.isBefore(startTime.minus(CHECK_IN_LEAD)) && now.isBefore(endTime);
    }

    /** 手動報到與撤銷：開始前 60 分鐘至結束後 7 天。 */
    public boolean isManualCheckInOpen(LocalDateTime now) {
        return !cancelled && !now.isBefore(startTime.minus(CHECK_IN_LEAD))
                && now.isBefore(endTime.plus(MANUAL_GRACE));
    }

    @Override
    public Registration register(Student student, LocalDateTime now) {
        if (!student.canRegister()) {
            throw new PermissionDeniedException("只有學生可以報名");
        }
        if (!acceptsChanges(now)) {
            throw new EventClosedException();
        }
        Optional<Registration> existing = registrationOf(student);
        if (existing.isPresent() && existing.get().isActive()) {
            throw new AlreadyRegisteredException();
        }
        if (isFull()) {
            throw new EventFullException();
        }
        if (existing.isPresent()) {
            existing.get().reactivate(now);
            return existing.get();
        }
        Registration registration = new Registration(this, student, now);
        registrations.add(registration);
        return registration;
    }

    /** 私人活動要輸入邀請碼才能報名，不分大小寫。 */
    public void requireInvite(String code) {
        if (inviteCode == null) {
            return;
        }
        if (code == null || code.isBlank()) {
            throw new RegistrationException("請輸入邀請碼");
        }
        if (!inviteCode.equalsIgnoreCase(code.strip())) {
            throw new RegistrationException("邀請碼不正確");
        }
    }

    @Override
    public void cancel(Student student, LocalDateTime now) {
        Registration registration = registrationOf(student)
                .filter(Registration::isActive)
                .orElseThrow(NotRegisteredException::new);
        if (!acceptsChanges(now)) {
            throw new EventClosedException();
        }
        if (registration.isCheckedIn()) {
            throw new RegistrationException("已報到，不能取消報名");
        }
        registration.cancel(now);
    }

    @Override
    public boolean isFull() {
        return registeredCount() >= capacity;
    }

    @Override
    public int remainingSeats() {
        return Math.max(0, capacity - registeredCount());
    }

    /** 有效報名人數；報名紀錄已載入時以紀錄為準。 */
    public int registeredCount() {
        return registrations == null ? storedRegisteredCount
                : (int) registrations.stream().filter(Registration::isActive).count();
    }

    public int checkedInCount() {
        return registrations == null ? storedCheckedInCount
                : (int) registrations.stream().filter(Registration::isCheckedIn).count();
    }

    public Optional<Registration> registrationOf(Student student) {
        return loadedRegistrations().stream().filter(r -> r.getStudent().equals(student)).findFirst();
    }

    /** 有效（未取消）的報名紀錄，依報名時間排序。 */
    public List<Registration> activeRegistrations() {
        return loadedRegistrations().stream().filter(Registration::isActive)
                .sorted(Comparator.comparing(Registration::getRegisteredAt))
                .toList();
    }

    /** 載入全部報名紀錄（由 Repository 呼叫）。 */
    public void attachRegistrations(List<Registration> loaded) {
        registrations = new CopyOnWriteArrayList<>(loaded);
    }

    private List<Registration> loadedRegistrations() {
        if (registrations == null) {
            throw new IllegalStateException("活動 " + id + " 的報名紀錄尚未載入");
        }
        return registrations;
    }

    /** 尚未開始也未取消時，才能報名、取消報名、編輯或取消活動。 */
    boolean acceptsChanges(LocalDateTime now) {
        return !cancelled && now.isBefore(startTime);
    }

    private void requireNotStarted(LocalDateTime now) {
        if (!acceptsChanges(now)) {
            throw new ValidationException("只有尚未開始的活動可以編輯或取消");
        }
    }

    private static void validate(EventDetails d, LocalDateTime now, int registered) {
        if (d.title() == null || d.title().isBlank() || length(d.title().strip()) > 50) {
            throw new ValidationException("標題必填，50 字以內");
        }
        if (d.description() != null && length(d.description()) > 2000) {
            throw new ValidationException("說明需在 2000 字以內");
        }
        if (d.location() == null || d.location().isBlank()) {
            throw new ValidationException("地點必填");
        }
        if (d.startTime() == null || !d.startTime().isAfter(now)) {
            throw new ValidationException("開始時間必須晚於現在");
        }
        if (d.endTime() == null || !d.endTime().isAfter(d.startTime())) {
            throw new ValidationException("結束時間必須晚於開始時間");
        }
        if (d.capacity() < 1) {
            throw new ValidationException("名額至少 1");
        }
        if (d.capacity() < registered) {
            throw new ValidationException("名額不可小於目前報名人數 " + registered);
        }
        BigDecimal hours = d.creditHours();
        if (hours != null && (hours.signum() <= 0 || hours.compareTo(MAX_HOURS) > 0
                || hours.remainder(HALF).signum() != 0)) {
            throw new ValidationException("認證時數以 0.5 小時為單位，最多 24");
        }
        String color = d.coverColor();
        if (color != null && !color.isBlank() && !Unit.COLOR.matcher(color).matches()) {
            throw new ValidationException("封面顏色格式不正確");
        }
        String code = d.inviteCode();
        if (code != null && !code.isBlank() && (length(code.strip()) < 4 || length(code.strip()) > 20)) {
            throw new ValidationException("邀請碼需 4 到 20 字");
        }
    }

    private static int length(String s) {
        return s.codePointCount(0, s.length());
    }

    private void apply(EventDetails d) {
        title = d.title().strip();
        description = d.description() == null ? "" : d.description().strip();
        location = d.location().strip();
        startTime = d.startTime();
        endTime = d.endTime();
        capacity = d.capacity();
        creditHours = d.creditHours();
        imageId = d.imageId();
        bannerId = d.bannerId();
        coverColor = d.coverColor() == null || d.coverColor().isBlank() ? null : d.coverColor().toLowerCase();
        coverLayout = d.coverLayout() == null ? CoverLayout.SPLIT : d.coverLayout();
        inviteCode = d.inviteCode() == null || d.inviteCode().isBlank() ? null : d.inviteCode().strip();
        category = d.category() == null ? EventCategory.OTHER : d.category();
    }

    public EventDetails getDetails() {
        return new EventDetails(title, description, location, startTime, endTime, capacity, creditHours, imageId,
                bannerId, coverColor, coverLayout, inviteCode, category);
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

    public String getDescription() {
        return description;
    }

    public String getLocation() {
        return location;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public int getCapacity() {
        return capacity;
    }

    /** 可能為 null（沒有設定認證時數）。 */
    public BigDecimal getCreditHours() {
        return creditHours;
    }

    /** 可能為 null（沒有圖片）。 */
    public String getImageId() {
        return imageId;
    }

    /** 可能為 null（沒有橫幅）。 */
    public String getBannerId() {
        return bannerId;
    }

    /** 可能為 null（用單位代表色）。 */
    public String getCoverColor() {
        return coverColor;
    }

    public CoverLayout getCoverLayout() {
        return coverLayout;
    }

    public EventCategory getCategory() {
        return category;
    }

    /** 私人活動：不出現在活動列表，報名要輸入邀請碼。 */
    public boolean isInviteOnly() {
        return inviteCode != null;
    }

    /** 可能為 null（公開活動）。只給主辦者看。 */
    public String getInviteCode() {
        return inviteCode;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Event e && id.equals(e.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
