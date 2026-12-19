package koikoi.core.event;

import java.time.LocalDateTime;

import koikoi.core.exception.AlreadyCheckedInException;
import koikoi.core.exception.CheckInException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.exception.ValidationException;
import koikoi.core.profile.Semester;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 一位學生在一場活動的報名紀錄（同一人同一活動只有一筆，取消後可再報名）。 */
public class Registration {
    private final Event event;
    private final Student student;
    private RegistrationStatus status;
    private LocalDateTime registeredAt;
    private LocalDateTime cancelledAt;
    private LocalDateTime checkedInAt;
    private CheckInType checkInType;
    private User checkedInBy;

    /** 新報名；只由 {@link Event#register} 建立，之後由 Repository 儲存。 */
    Registration(Event event, Student student, LocalDateTime now) {
        this(event, student, RegistrationStatus.REGISTERED, now, null, null, null, null);
    }

    /** 從儲存載入用。 */
    public Registration(Event event, Student student, RegistrationStatus status,
            LocalDateTime registeredAt, LocalDateTime cancelledAt,
            LocalDateTime checkedInAt, CheckInType checkInType, User checkedInBy) {
        this.event = event;
        this.student = student;
        this.status = status;
        this.registeredAt = registeredAt;
        this.cancelledAt = cancelledAt;
        this.checkedInAt = checkedInAt;
        this.checkInType = checkInType;
        this.checkedInBy = checkedInBy;
    }

    /** 記錄報到。報到時間窗由呼叫端依報到方式檢查。 */
    public void checkIn(User by, CheckInType type, LocalDateTime now) {
        if (by.equals(student)) {
            throw new CheckInException("不能替自己報到");
        }
        if (!isActive()) {
            throw new NotRegisteredException();
        }
        if (isCheckedIn()) {
            throw new AlreadyCheckedInException(this);
        }
        checkedInAt = now;
        checkInType = type;
        checkedInBy = by;
    }

    /** 撤銷誤報到，必須填原因（原因由呼叫端寫入稽核紀錄）。 */
    public void undoCheckIn(User by, String reason) {
        if (by.equals(student)) {
            throw new CheckInException("不能替自己撤銷報到");
        }
        if (!isCheckedIn()) {
            throw new CheckInException("尚未報到");
        }
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("請填寫撤銷原因");
        }
        checkedInAt = null;
        checkInType = null;
        checkedInBy = null;
    }

    public ParticipationState stateAt(LocalDateTime now) {
        if (event.isCancelled()) {
            return ParticipationState.EVENT_CANCELLED;
        }
        if (!isActive()) {
            return ParticipationState.CANCELLED;
        }
        if (isCheckedIn()) {
            return ParticipationState.ATTENDED;
        }
        return now.isBefore(event.getEndTime()) ? ParticipationState.UPCOMING : ParticipationState.ABSENT;
    }

    /** 依活動開始日期計算的學期。 */
    public Semester semester() {
        return Semester.of(event.getStartTime().toLocalDate());
    }

    void cancel(LocalDateTime now) {
        status = RegistrationStatus.CANCELLED;
        cancelledAt = now;
    }

    void reactivate(LocalDateTime now) {
        status = RegistrationStatus.REGISTERED;
        registeredAt = now;
        cancelledAt = null;
    }

    public boolean isActive() {
        return status == RegistrationStatus.REGISTERED;
    }

    public boolean isCheckedIn() {
        return checkedInAt != null;
    }

    public Event getEvent() {
        return event;
    }

    public Student getStudent() {
        return student;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    public LocalDateTime getRegisteredAt() {
        return registeredAt;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public LocalDateTime getCheckedInAt() {
        return checkedInAt;
    }

    public CheckInType getCheckInType() {
        return checkInType;
    }

    public User getCheckedInBy() {
        return checkedInBy;
    }
}
