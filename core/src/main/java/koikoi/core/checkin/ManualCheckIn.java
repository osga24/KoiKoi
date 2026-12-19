package koikoi.core.checkin;

import java.time.Instant;
import java.time.LocalDateTime;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 以學號手動報到（學生手機沒電時，或活動結束後 7 天內補登）。 */
public class ManualCheckIn implements CheckInMethod {
    @Override
    public CheckInType type() {
        return CheckInType.MANUAL;
    }

    @Override
    public boolean isOpen(Event event, LocalDateTime now) {
        return event.isManualCheckInOpen(now);
    }

    @Override
    public Registration resolve(User operator, Event event, String studentId, Instant now) {
        String wanted = studentId == null ? "" : studentId.strip();
        Student student = event.activeRegistrations().stream()
                .map(Registration::getStudent)
                .filter(s -> s.getStudentId().equalsIgnoreCase(wanted))
                .findFirst()
                .orElseThrow(NotRegisteredException::new);
        return CheckInMethod.registrationFor(operator, event, student);
    }
}
