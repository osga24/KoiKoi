package koikoi.core.profile;

import static koikoi.core.support.Fixtures.details;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.support.Fixtures;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class ParticipationSummaryTest {
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 12, 0);

    final Unit unit = Fixtures.unit("D1", "吉他社");
    final Student me = Fixtures.student("U1", "B11234567");
    final Staff organizer = Fixtures.staff("U9", "guitar");

    Event event(String id, LocalDate day, String hours, boolean cancelled) {
        LocalDateTime start = day.atTime(14, 0);
        return new Event(id, unit, details("活動" + id, start, start.plusHours(2), 50,
                hours == null ? null : new BigDecimal(hours)), cancelled, "U9", start, start, 0, 0);
    }

    Registration attended(String id, LocalDate day, String hours) {
        Event e = event(id, day, hours, false);
        return new Registration(e, me, RegistrationStatus.REGISTERED, e.getStartTime().minusDays(3), null,
                e.getStartTime(), CheckInType.QR, organizer);
    }

    Registration registered(String id, LocalDate day) {
        Event e = event(id, day, null, false);
        return new Registration(e, me, RegistrationStatus.REGISTERED, e.getStartTime().minusDays(3), null,
                null, null, null);
    }

    final Registration oct = attended("A", LocalDate.of(2026, 10, 15), "2");
    final Registration march = attended("B", LocalDate.of(2026, 3, 10), null);
    final Registration nov = attended("C", LocalDate.of(2026, 11, 1), "1.5");
    final Registration absentDec = registered("D", LocalDate.of(2026, 12, 1));
    final Registration absentSep = registered("E", LocalDate.of(2026, 9, 1));
    final Registration upcomingJan = registered("G", LocalDate.of(2027, 1, 5));
    final Registration upcomingDec = registered("F", LocalDate.of(2026, 12, 25));
    final Registration today = registered("T", NOW.toLocalDate());
    final Registration cancelledByMe = new Registration(event("H", LocalDate.of(2026, 12, 28), null, false), me,
            RegistrationStatus.CANCELLED, NOW.minusDays(5), NOW.minusDays(4), null, null, null);
    final Registration eventCancelled = new Registration(event("I", LocalDate.of(2026, 12, 29), null, true), me,
            RegistrationStatus.REGISTERED, NOW.minusDays(5), null, null, null, null);

    final ParticipationSummary summary = ParticipationSummary.of(List.of(
            upcomingJan, oct, absentSep, march, cancelledByMe, nov, absentDec, eventCancelled, upcomingDec, today),
            NOW);

    @Test
    void attendedGroupedBySemesterNewestFirst() {
        assertEquals(List.of(new Semester(115, 1), new Semester(114, 2)),
                summary.semesters().stream().map(ParticipationSummary.SemesterGroup::semester).toList());
        assertEquals(List.of(oct, nov), summary.semesters().get(0).registrations());
        assertEquals(List.of(march), summary.semesters().get(1).registrations());
        assertEquals(List.of(nov, oct, march), summary.attended());
    }

    @Test
    void countsAndHoursIgnoreMissingHours() {
        assertEquals(3, summary.totalCount());
        assertEquals(2, summary.thisSemesterCount());
        assertEquals(0, new BigDecimal("3.5").compareTo(summary.totalHours()));
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.semesters().get(1).hours()));
    }

    @Test
    void upcomingByStartAbsentNewestFirst() {
        assertEquals(List.of(today, upcomingDec, upcomingJan), summary.upcoming());
        assertEquals(List.of(absentDec, absentSep), summary.absent());
    }

    @Test
    void cancelledRegistrationsAppearNowhere() {
        List<Registration> shown = new ArrayList<>(summary.attended());
        shown.addAll(summary.upcoming());
        shown.addAll(summary.absent());
        assertTrue(shown.stream().noneMatch(r -> r == cancelledByMe || r == eventCancelled));
    }

    @Test
    void emptyHistory() {
        ParticipationSummary empty = ParticipationSummary.of(List.of(), NOW);
        assertEquals(0, empty.totalCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(empty.totalHours()));
        assertTrue(empty.upcoming().isEmpty() && empty.absent().isEmpty());
    }
}
