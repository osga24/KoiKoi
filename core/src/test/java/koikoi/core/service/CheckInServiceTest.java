package koikoi.core.service;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.admin;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.checkin.RollingCode;
import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.AlreadyCheckedInException;
import koikoi.core.exception.CheckInClosedException;
import koikoi.core.exception.CheckInException;
import koikoi.core.exception.InvalidTicketException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.TicketExpiredException;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;
import koikoi.core.support.InMemoryEventRepository;
import koikoi.core.support.InMemoryRegistrationRepository;
import koikoi.core.support.InMemoryTicketRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.support.RecordingAuditLog.Entry;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class CheckInServiceTest {
    final MutableClock clock = new MutableClock(T0);
    final InMemoryRegistrationRepository registrations = new InMemoryRegistrationRepository();
    final InMemoryEventRepository events = new InMemoryEventRepository(registrations);
    final InMemoryTicketRepository tickets = new InMemoryTicketRepository();
    final RecordingAuditLog audit = new RecordingAuditLog();
    final CheckInService service = new CheckInService(events, registrations, tickets,
            RollingCode.withRandomKey(), new InlineTransactionRunner(), audit, clock);

    final Unit club = unit("D1", "吉他社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Student alice = student("U1", "B11234567");
    Event event;

    @BeforeEach
    void setUp() {
        event = publish("E1", T0.plusMinutes(30));
        register(event, alice);
    }

    Event publish(String id, LocalDateTime start) {
        Event e = Fixtures.event(id, club, start, 50, T0.minusDays(1));
        events.save(e);
        return e;
    }

    void register(Event e, Student s) {
        registrations.save(e.register(s, T0.minusDays(1)));
    }

    @Test
    void scanRecordsQrCheckIn() {
        Registration r = service.scan(organizer, "E1", service.currentCode(alice));

        assertTrue(r.isCheckedIn());
        assertEquals(CheckInType.QR, r.getCheckInType());
        assertSame(organizer, r.getCheckedInBy());
        assertEquals(T0, r.getCheckedInAt());
        assertTrue(registrations.isCheckedInStored(r));
        assertEquals(RollingCode.stepAt(clock.instant()), tickets.findByOwner(alice).orElseThrow().getLastUsedStep());
    }

    @Test
    void adminMayScanAnyUnit() {
        Staff root = admin(staff("U6", "root"));
        assertTrue(service.scan(root, "E1", service.currentCode(alice)).isCheckedIn());
    }

    @Test
    void currentCodeKeepsOneTicketPerStudent() {
        RollingCode.Payload first = RollingCode.parse(service.currentCode(alice));
        clock.advance(Duration.ofSeconds(15));
        RollingCode.Payload second = RollingCode.parse(service.currentCode(alice));

        assertEquals(first.ticketId(), second.ticketId());
        assertNotEquals(first.step(), second.step());
        assertThrows(PermissionDeniedException.class, () -> service.currentCode(organizer));
    }

    // 規格 5.4 的檢查順序：每個測試都讓「後面的」檢查也會失敗，確認先擋下的是前一步

    @Test
    void step1PermissionBeforeWindow() {
        clock.set(T0.minusDays(3));
        Staff stranger = staff("U8", "someone");
        assertThrows(PermissionDeniedException.class, () -> service.scan(stranger, "E1", "garbage"));
    }

    @Test
    void step2WindowBeforeCode() {
        publish("E2", T0.plusMinutes(61));
        assertThrows(CheckInClosedException.class, () -> service.scan(organizer, "E2", "garbage"));
    }

    @Test
    void step2ScanClosesAtEnd() {
        String code = service.currentCode(alice);
        clock.set(event.getEndTime());
        assertThrows(CheckInClosedException.class, () -> service.scan(organizer, "E1", code));
    }

    @Test
    void step3GarbageOrUnknownTicket() {
        assertThrows(InvalidTicketException.class, () -> service.scan(organizer, "E1", "not-a-code"));
        assertThrows(InvalidTicketException.class, () -> service.scan(organizer, "E1", "KOI1.unknown.1.mac"));
    }

    @Test
    void step4OwnCodeBeforeRegistrationCheck() {
        Student officer = organizerOf(student("U3", "B11234569"), club);
        String own = service.currentCode(officer);

        var ex = assertThrows(CheckInException.class, () -> service.scan(officer, "E1", own));
        assertEquals("不能替自己報到", ex.getMessage());
    }

    @Test
    void step5NotRegistered() {
        Student bob = student("U2", "B11234568");
        String code = service.currentCode(bob);
        assertThrows(NotRegisteredException.class, () -> service.scan(organizer, "E1", code));
    }

    @Test
    void step6AlreadyCheckedInEvenWithStaleCode() {
        String code = service.currentCode(alice);
        service.scan(organizer, "E1", code);
        clock.advance(Duration.ofMinutes(5));

        var ex = assertThrows(AlreadyCheckedInException.class, () -> service.scan(organizer, "E1", code));
        assertEquals(T0, ex.getRegistration().getCheckedInAt());
    }

    @Test
    void step7UsedCodeCannotBeReusedElsewhere() {
        register(publish("E2", T0.plusMinutes(30)), alice);
        String code = service.currentCode(alice);
        service.scan(organizer, "E1", code);

        assertThrows(TicketExpiredException.class, () -> service.scan(organizer, "E2", code));

        clock.advance(Duration.ofSeconds(15));
        assertTrue(service.scan(organizer, "E2", service.currentCode(alice)).isCheckedIn());
    }

    @Test
    void step7CodeOlderThanThirtySeconds() {
        String code = service.currentCode(alice);
        clock.advance(Duration.ofSeconds(30));
        assertThrows(TicketExpiredException.class, () -> service.scan(organizer, "E1", code));
    }

    @Test
    void step7CodeFromPreviousStepAccepted() {
        String code = service.currentCode(alice);
        clock.advance(Duration.ofSeconds(29));
        assertTrue(service.scan(organizer, "E1", code).isCheckedIn());
    }

    @Test
    void concurrentCheckInCaughtByConditionalUpdate() {
        registrations.markCheckedIn(registrations.findByEvent("E1").getFirst());
        String code = service.currentCode(alice);
        assertThrows(AlreadyCheckedInException.class, () -> service.scan(organizer, "E1", code));
    }

    @Test
    void manualByStudentIdIgnoresCaseAndIsAudited() {
        Registration r = service.manual(organizer, "E1", " b11234567 ");

        assertSame(alice, r.getStudent());
        assertEquals(CheckInType.MANUAL, r.getCheckInType());
        assertTrue(registrations.isCheckedInStored(r));
        assertEquals(List.of(new Entry(organizer, "MANUAL_CHECK_IN", "E1", "B11234567")), audit.entries);
    }

    @Test
    void manualOpenUntilSevenDaysAfterEnd() {
        clock.set(event.getEndTime().plusDays(6));
        assertTrue(service.manual(organizer, "E1", "B11234567").isCheckedIn());

        clock.set(event.getEndTime().plusDays(7));
        assertThrows(CheckInClosedException.class, () -> service.manual(organizer, "E1", "B11234567"));
    }

    @Test
    void manualUnknownStudentId() {
        assertThrows(NotRegisteredException.class, () -> service.manual(organizer, "E1", "B99999999"));
        assertTrue(audit.entries.isEmpty());
    }

    @Test
    void manualCannotCheckInSelf() {
        Student officer = organizerOf(student("U3", "B11234569"), club);
        register(event, officer);

        var ex = assertThrows(CheckInException.class, () -> service.manual(officer, "E1", "B11234569"));
        assertEquals("不能替自己報到", ex.getMessage());
    }

    @Test
    void undoRequiresReason() {
        Registration r = service.manual(organizer, "E1", "B11234567");
        audit.entries.clear();

        assertThrows(ValidationException.class, () -> service.undo(organizer, "E1", alice.getId(), " "));
        assertThrows(ValidationException.class, () -> service.undo(organizer, "E1", alice.getId(), null));
        assertTrue(r.isCheckedIn());
        assertTrue(audit.entries.isEmpty());
    }

    @Test
    void undoClearsCheckInAndIsAudited() {
        Registration r = service.scan(organizer, "E1", service.currentCode(alice));

        service.undo(organizer, "E1", alice.getId(), " 掃錯人 ");

        assertFalse(r.isCheckedIn());
        assertFalse(registrations.isCheckedInStored(r));
        assertEquals(new Entry(organizer, "UNDO_CHECK_IN", "E1", "B11234567 掃錯人"), audit.entries.getLast());
        assertTrue(service.manual(organizer, "E1", "B11234567").isCheckedIn());
    }

    @Test
    void organizerOfAnotherUnitIsDenied() {
        Staff rival = organizerOf(staff("U7", "dance"), unit("D2", "熱舞社"));
        service.manual(organizer, "E1", "B11234567");
        String code = service.currentCode(alice);

        assertThrows(PermissionDeniedException.class, () -> service.scan(rival, "E1", code));
        assertThrows(PermissionDeniedException.class, () -> service.manual(rival, "E1", "B11234567"));
        assertThrows(PermissionDeniedException.class, () -> service.undo(rival, "E1", alice.getId(), "誤刷"));
        assertThrows(PermissionDeniedException.class, () -> service.checkInEvent(rival, "E1"));
        assertTrue(event.registrationOf(alice).orElseThrow().isCheckedIn());
    }
}
