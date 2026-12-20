package koikoi.core.support;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import koikoi.core.event.Event;
import koikoi.core.event.EventDetails;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.AdminRole;
import koikoi.core.user.OrganizerRole;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

public final class Fixtures {
    public static final String DOMAIN = "yuntech.edu.tw";
    /** 整分鐘，剛好落在 15 秒時段的開頭。 */
    public static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 10, 0);

    private Fixtures() {
    }

    public static Unit unit(String id, String name) {
        return new Unit(id, name, UnitType.CLUB, "", "#e8743b", true, T0);
    }

    /** 已完成首次登入的學生。 */
    public static Student student(String id, String studentId) {
        return new Student(id, studentId.toLowerCase() + "@" + DOMAIN, studentId, "學生" + studentId, T0, T0);
    }

    public static Staff staff(String id, String local) {
        return new Staff(id, local + "@" + DOMAIN, "職員" + local, T0, T0);
    }

    public static <U extends User> U organizerOf(U user, Unit unit) {
        user.replaceRoles(List.of(new OrganizerRole(unit)));
        return user;
    }

    public static <U extends User> U admin(U user) {
        user.replaceRoles(List.of(new AdminRole()));
        return user;
    }

    public static EventDetails details(LocalDateTime start, int capacity) {
        return details("社課", start, start.plusHours(2), capacity, null);
    }

    public static EventDetails details(String title, LocalDateTime start, LocalDateTime end, int capacity,
            BigDecimal creditHours) {
        return new EventDetails(title, "說明", "EN101", start, end, capacity, creditHours, null, null, null, null, null,
                null);
    }

    /** 新活動，報名紀錄已載入（空的）。 */
    public static Event event(String id, Unit unit, LocalDateTime start, int capacity, LocalDateTime now) {
        return Event.create(id, unit, details(start, capacity), "U0", now);
    }
}
