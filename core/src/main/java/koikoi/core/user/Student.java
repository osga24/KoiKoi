package koikoi.core.user;

import java.time.LocalDateTime;
import java.util.List;

import koikoi.core.event.Event;
import koikoi.core.event.Registration;

/** 學生：信箱帳號為學號，可以報名活動。 */
public class Student extends User {
    private final String studentId;

    public Student(String id, String email, String studentId, String name,
            LocalDateTime consentAt, LocalDateTime createdAt) {
        super(id, email, name, consentAt, createdAt);
        this.studentId = studentId;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    protected List<MenuItem> identityMenu() {
        return List.of(MenuItem.MY_EVENTS);
    }

    public Registration registerEvent(Event event, LocalDateTime now) {
        return event.register(this, now);
    }

    public void cancelEvent(Event event, LocalDateTime now) {
        event.cancel(this, now);
    }

    public String getStudentId() {
        return studentId;
    }
}
