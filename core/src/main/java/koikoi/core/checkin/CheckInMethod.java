package koikoi.core.checkin;

import java.time.Instant;
import java.time.LocalDateTime;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.AlreadyCheckedInException;
import koikoi.core.exception.CheckInException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 報到方式（策略）。新增報到方式（例：刷學生證）只要新增一個實作。 */
public interface CheckInMethod {
    CheckInType type();

    /** 此方式在 {@code now} 是否開放報到。 */
    boolean isOpen(Event event, LocalDateTime now);

    /**
     * 依輸入找出要報到的報名紀錄並完成驗證；失敗時丟出對應的例外。
     *
     * @param input QR code 內容或學號，依實作而定
     */
    Registration resolve(User operator, Event event, String input, Instant now);

    /** 共用檢查，順序依規格 5.4 的 4–6 步：不是本人、有報名、尚未報到。 */
    static Registration registrationFor(User operator, Event event, Student student) {
        if (operator.equals(student)) {
            throw new CheckInException("不能替自己報到");
        }
        Registration registration = event.registrationOf(student)
                .filter(Registration::isActive)
                .orElseThrow(NotRegisteredException::new);
        if (registration.isCheckedIn()) {
            throw new AlreadyCheckedInException(registration);
        }
        return registration;
    }
}
