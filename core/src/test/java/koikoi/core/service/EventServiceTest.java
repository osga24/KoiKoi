package koikoi.core.service;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.details;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventDetails;
import koikoi.core.event.EventView;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.exception.DataAccessException;
import koikoi.core.exception.EventFullException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.RegistrationException;
import koikoi.core.exception.ValidationException;
import koikoi.core.notify.Notification;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.support.InMemoryEventRepository;
import koikoi.core.support.InMemoryRegistrationRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.support.RecordingNotificationChannel;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class EventServiceTest {
    final MutableClock clock = new MutableClock(T0);
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryRegistrationRepository registrations = new InMemoryRegistrationRepository();
    final InMemoryEventRepository events = new InMemoryEventRepository(registrations);
    final RecordingAuditLog audit = new RecordingAuditLog();
    final RecordingNotificationChannel notifications = new RecordingNotificationChannel();
    final EventService service = new EventService(events, units, registrations, new InlineTransactionRunner(),
            audit, notifications, clock);

    final Unit club = unit("D1", "吉他社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Student alice = student("U1", "B11234567");
    final Student bob = student("U2", "B11234568");
    Event event;

    @BeforeEach
    void setUp() {
        units.save(club);
        event = service.create(organizer, "D1", details(T0.plusDays(1), 1));
    }

    @Test
    void onlyStudentsMayRegister() {
        Staff staff = organizerOf(staff("U2", "office"), club);
        assertThrows(PermissionDeniedException.class, () -> service.register(staff, event.getId(), null));
    }

    @Test
    void welcomeRequiredBeforeRegistering() {
        Student fresh = new Student("U3", "b11234569@yuntech.edu.tw", "B11234569", null, null, T0);
        assertThrows(ValidationException.class, () -> service.register(fresh, event.getId(), null));
    }

    @Test
    void registerAndCancelArePersisted() {
        service.register(alice, event.getId(), null);
        assertThrows(EventFullException.class, () -> service.register(bob, event.getId(), null));

        service.cancelRegistration(alice, event.getId());

        assertEquals(RegistrationStatus.CANCELLED, registrations.findByStudent(alice).getFirst().getStatus());
        assertEquals(0, service.find(event.getId()).registeredCount());
    }

    @Test
    void organizerOfAnotherUnitCannotManage() {
        Unit dance = unit("D2", "熱舞社");
        units.save(dance);
        Staff rival = organizerOf(staff("U7", "dance"), dance);

        assertThrows(PermissionDeniedException.class, () -> service.create(rival, "D1", details(T0.plusDays(1), 5)));
        assertThrows(PermissionDeniedException.class, () -> service.cancelEvent(rival, event.getId()));
        assertThrows(PermissionDeniedException.class, () -> service.guests(rival, event.getId()));
    }

    @Test
    void exportGuestsIsAudited() {
        service.register(alice, event.getId(), null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        service.exportGuests(organizer, event.getId(), out);

        assertTrue(out.size() > 0);
        assertEquals(List.of("EXPORT_GUESTS"), audit.entries.stream().map(RecordingAuditLog.Entry::action).toList());
    }

    @Test
    void viewTellsWhatEachUserCanDo() {
        EventView anonymous = service.view(null, event.getId());
        assertNull(anonymous.registration());
        assertFalse(anonymous.canRegister() || anonymous.canCancel() || anonymous.canManage());

        assertTrue(service.view(alice, event.getId()).canRegister());
        EventView manager = service.view(organizer, event.getId());
        assertTrue(manager.canManage() && !manager.canRegister());
        Student fresh = new Student("U3", "b11234569@yuntech.edu.tw", "B11234569", null, null, T0);
        assertFalse(service.view(fresh, event.getId()).canRegister());

        service.register(alice, event.getId(), null);
        EventView registered = service.view(alice, event.getId());
        assertTrue(registered.registration().isActive() && registered.canCancel() && !registered.canRegister());
        // 額滿時其他學生不能報名
        assertFalse(service.view(student("U2", "B11234568"), event.getId()).canRegister());

        service.cancelRegistration(alice, event.getId());
        EventView cancelled = service.view(alice, event.getId());
        assertFalse(cancelled.registration().isActive() || cancelled.canCancel());
        assertTrue(cancelled.canRegister());

        service.register(alice, event.getId(), null);
        clock.advance(Duration.ofDays(1));
        assertFalse(service.view(alice, event.getId()).canCancel());
    }

    @Test
    void myEventsKeepsCheckedInUntilTheEventEnds() {
        Event other = service.create(organizer, "D1", details(T0.plusDays(2), 5));
        Event dropped = service.create(organizer, "D1", details(T0.plusDays(3), 5));
        service.register(alice, other.getId(), null);
        service.register(alice, dropped.getId(), null);
        service.cancelRegistration(alice, dropped.getId());
        registrations.save(new Registration(event, alice, RegistrationStatus.REGISTERED, T0, null,
                T0.plusDays(1), CheckInType.MANUAL, organizer));

        assertEquals(List.of(event.getId(), other.getId()),
                service.myEvents(alice).stream().map(r -> r.getEvent().getId()).toList());

        clock.advance(Duration.ofDays(1).plusHours(3));
        assertEquals(List.of(other.getId()), service.myEvents(alice).stream().map(r -> r.getEvent().getId()).toList());
    }

    @Test
    void staffHasEmptyParticipation() {
        assertEquals(0, service.participation(organizer).totalCount());
    }

    @Test
    void blankUnitFilterMeansAnyUnit() {
        assertEquals(1, service.search(null, " ", null, null, null).size());
    }

    @Test
    void searchFiltersByCategory() {
        Event talk = service.create(organizer, "D1", new EventDetails("職涯講座", "說明", "EN101", T0.plusDays(2),
                T0.plusDays(2).plusHours(2), 5, null, null, null, null, null, null, EventCategory.LECTURE));

        assertEquals(EventCategory.OTHER, event.getCategory());
        assertEquals(List.of(talk.getId()), ids(service.search(null, null, EventCategory.LECTURE, null, null)));
        assertEquals(List.of(event.getId()), ids(service.search(null, null, EventCategory.OTHER, null, null)));
        assertEquals(2, service.search(null, null, null, null, null).size());
        assertTrue(service.search("職涯", null, EventCategory.SPORTS, null, null).isEmpty());
    }

    @Test
    void movingTheTimeNotifiesRegisteredStudents() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);
        service.register(bob, party.getId(), null);
        LocalDateTime start = LocalDateTime.of(2026, 12, 22, 14, 30);

        service.edit(organizer, party.getId(), details("社課", start, start.plusHours(2), 5, null));

        assertEquals(1, notifications.sent.size());
        RecordingNotificationChannel.Sent sent = notifications.sent.getFirst();
        assertEquals(List.of(alice, bob), sent.recipients());
        assertEquals(new Notification("活動變更：社課", "改為 12/22 14:30 開始，地點：EN101", "/events/" + party.getId()),
                sent.notification());
    }

    @Test
    void movingTheLocationNotifies() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);

        service.edit(organizer, party.getId(), withLocation(party, "活動中心"));

        assertEquals(List.of(new RecordingNotificationChannel.Sent(List.of(alice),
                new Notification("活動變更：社課", "改為 12/21 10:00 開始，地點：活動中心", "/events/" + party.getId()))),
                notifications.sent);
    }

    @Test
    void editingOnlyTheDescriptionNotifiesNobody() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);

        service.edit(organizer, party.getId(), new EventDetails("社課", "改了說明", "EN101", party.getStartTime(),
                party.getEndTime(), 5, null, null, null, null, null, null, null));

        assertEquals("改了說明", service.find(party.getId()).getDescription());
        assertTrue(notifications.sent.isEmpty());
    }

    @Test
    void cancellingNotifiesOnlyActiveRegistrations() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);
        service.register(bob, party.getId(), null);
        service.cancelRegistration(bob, party.getId());

        service.cancelEvent(organizer, party.getId());

        assertEquals(List.of(new RecordingNotificationChannel.Sent(List.of(alice),
                new Notification("活動取消：社課", "吉他社已取消原訂 12/21 10:00 的活動", "/events/" + party.getId()))),
                notifications.sent);
    }

    @Test
    void rejectedChangesNotifyNobodyAndChangeNothing() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);
        clock.advance(Duration.ofDays(1));

        assertThrows(ValidationException.class,
                () -> service.edit(organizer, party.getId(), withLocation(party, "活動中心")));
        assertThrows(ValidationException.class, () -> service.cancelEvent(organizer, party.getId()));

        Event stored = service.find(party.getId());
        assertEquals("EN101", stored.getLocation());
        assertFalse(stored.isCancelled());
        assertTrue(notifications.sent.isEmpty());
    }

    @Test
    void noRegistrationsMeansNoSend() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));

        service.edit(organizer, party.getId(), withLocation(party, "活動中心"));
        service.cancelEvent(organizer, party.getId());

        assertTrue(notifications.sent.isEmpty());
    }

    @Test
    void failedCommitNotifiesNobody() {
        Event party = service.create(organizer, "D1", details(T0.plusDays(1), 5));
        service.register(alice, party.getId(), null);
        EventService failing = new EventService(events, units, registrations, new TransactionRunner() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                work.get();
                throw new DataAccessException("commit 失敗");
            }
        }, audit, notifications, clock);

        assertThrows(DataAccessException.class,
                () -> failing.edit(organizer, party.getId(), withLocation(party, "活動中心")));
        assertThrows(DataAccessException.class, () -> failing.cancelEvent(organizer, party.getId()));

        assertTrue(notifications.sent.isEmpty());
    }

    private Event privateEvent() {
        return service.create(organizer, "D1", new EventDetails("CPR 課程", "說明", "EN101", T0.plusDays(2),
                T0.plusDays(2).plusHours(2), 5, null, null, null, null, null, "CPR2026", null));
    }

    @Test
    void privateEventsOnlyListedForTheUnit() {
        Event hidden = privateEvent();

        assertEquals(List.of(event.getId()), ids(service.upcoming()));
        assertTrue(service.search("CPR", null, null, null, null).isEmpty());
        assertEquals(List.of(event.getId()), ids(service.publicEventsOf(club)));
        assertEquals(List.of(event.getId(), hidden.getId()), ids(service.eventsOf(club)));
    }

    @Test
    void registeringPrivateEventChecksTheCode() {
        Event hidden = privateEvent();

        assertThrows(RegistrationException.class, () -> service.register(alice, hidden.getId(), "WRONG1"));
        assertTrue(registrations.findByStudent(alice).isEmpty());

        assertTrue(service.register(alice, hidden.getId(), "cpr2026").isActive());
        assertEquals(1, service.find(hidden.getId()).registeredCount());
    }

    @Test
    void tooManyWrongInviteCodesLocksTheStudentOut() {
        Event hidden = privateEvent();
        for (int i = 0; i < EventService.MAX_WRONG_INVITES; i++) {
            assertThrows(RegistrationException.class, () -> service.register(alice, hidden.getId(), "WRONG1"));
        }
        RegistrationException locked = assertThrows(RegistrationException.class,
                () -> service.register(alice, hidden.getId(), "CPR2026"));
        assertEquals("邀請碼錯誤次數過多，請向主辦者確認", locked.getMessage());

        // 次數分開算；沒填不算猜錯
        assertThrows(RegistrationException.class, () -> service.register(bob, hidden.getId(), " "));
        for (int i = 1; i < EventService.MAX_WRONG_INVITES; i++) {
            assertThrows(RegistrationException.class, () -> service.register(bob, hidden.getId(), "WRONG1"));
        }
        assertTrue(service.register(bob, hidden.getId(), "CPR2026").isActive());
    }

    @Test
    void publicParticipationLeavesOutPrivateEvents() {
        Event hidden = privateEvent();
        for (Event e : List.of(event, hidden)) {
            registrations.save(new Registration(e, alice, RegistrationStatus.REGISTERED, T0, null,
                    e.getStartTime(), CheckInType.MANUAL, organizer));
        }

        assertEquals(2, service.participation(alice).totalCount());
        assertEquals(List.of(event.getId()), service.publicParticipation(alice).attended().stream()
                .map(r -> r.getEvent().getId()).toList());
    }

    private static List<String> ids(List<Event> list) {
        return list.stream().map(Event::getId).toList();
    }

    private static EventDetails withLocation(Event event, String location) {
        return new EventDetails(event.getTitle(), event.getDescription(), location, event.getStartTime(),
                event.getEndTime(), event.getCapacity(), event.getCreditHours(), event.getImageId(),
                event.getBannerId(), event.getCoverColor(), event.getCoverLayout(), event.getInviteCode(),
                event.getCategory());
    }
}
