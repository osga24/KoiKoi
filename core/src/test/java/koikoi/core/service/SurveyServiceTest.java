package koikoi.core.service;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.details;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.InMemoryEventRepository;
import koikoi.core.support.InMemoryRegistrationRepository;
import koikoi.core.support.InMemorySurveyRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.support.RecordingNotificationChannel;
import koikoi.core.survey.FeedbackState;
import koikoi.core.survey.Question;
import koikoi.core.survey.QuestionType;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

class SurveyServiceTest {
    final MutableClock clock = new MutableClock(T0);
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryRegistrationRepository registrations = new InMemoryRegistrationRepository();
    final InMemoryEventRepository events = new InMemoryEventRepository(registrations);
    final InMemorySurveyRepository surveys = new InMemorySurveyRepository();
    final RecordingAuditLog audit = new RecordingAuditLog();
    final EventService eventService = new EventService(events, units, registrations, new InlineTransactionRunner(),
            audit, new RecordingNotificationChannel(), clock);
    final RecordingNotificationChannel notifications = new RecordingNotificationChannel();
    final SurveyService service = new SurveyService(surveys, events, registrations, new InlineTransactionRunner(),
            audit, notifications, clock);

    final Unit club = unit("D1", "吉他社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Student alice = student("U1", "B11234567");
    final Student bob = student("U2", "B11234568");
    final List<Question> questions = List.of(
            new Question(QuestionType.RATING, "滿意度", true, List.of()),
            new Question(QuestionType.MULTI, "喜歡的部分", false, List.of("講者", "點心")));
    Event event;

    @BeforeEach
    void setUp() {
        units.save(club);
        event = eventService.create(organizer, "D1", details(T0.plusDays(1), 10));
        eventService.register(alice, event.getId(), null);
        eventService.register(bob, event.getId(), null);
        checkIn(alice);
    }

    void checkIn(Student student) {
        Registration r = registrations.findByStudent(student).getFirst();
        r.checkIn(organizer, CheckInType.MANUAL, event.getStartTime());
        registrations.save(r);
    }

    void openAfterEnd() {
        clock.set(event.getEndTime().plusMinutes(5));
        service.open(organizer, event.getId());
    }

    List<String> lastRecipients() {
        return notifications.sent.getLast().recipients().stream().map(User::getId).toList();
    }

    @Test
    void onlyOrganizersManageSurvey() {
        Unit dance = unit("D2", "熱舞社");
        units.save(dance);
        Staff rival = organizerOf(staff("U7", "dance"), dance);

        assertThrows(PermissionDeniedException.class, () -> service.save(rival, event.getId(), questions));
        assertThrows(PermissionDeniedException.class, () -> service.save(alice, event.getId(), questions));
        service.save(organizer, event.getId(), questions);
        assertThrows(PermissionDeniedException.class, () -> service.report(rival, event.getId()));
        assertThrows(PermissionDeniedException.class, () -> service.remove(rival, event.getId()));
        assertEquals("SAVE_SURVEY", audit.entries.getLast().action());
        clock.set(event.getStartTime());
        assertThrows(PermissionDeniedException.class, () -> service.open(rival, event.getId()));
        assertThrows(PermissionDeniedException.class, () -> service.close(rival, event.getId()));
    }

    @Test
    void eventWithoutSurveyHasNoState() {
        assertNull(service.stateFor(alice, event, registrations.findByStudent(alice).getFirst()));
        assertNull(service.stateFor(null, event, null));
        assertThrows(NotFoundException.class, () -> service.form(alice, event.getId()));
        assertNull(service.report(organizer, event.getId()).survey());
    }

    @Test
    void designedAheadOpenedByOrganizer() {
        service.save(organizer, event.getId(), questions);
        List<List<String>> answers = List.of(List.of("5"), List.of("點心"));

        assertEquals(FeedbackState.NOT_YET, service.form(alice, event.getId()).state());
        assertThrows(ValidationException.class, () -> service.submit(alice, event.getId(), answers));
        assertEquals(List.of(), service.pending(alice));
        ValidationException early = assertThrows(ValidationException.class,
                () -> service.open(organizer, event.getId()));
        assertEquals("活動開始後才能開放填寫", early.getMessage());
        assertEquals(List.of(), notifications.sent);

        clock.set(event.getStartTime());
        service.open(organizer, event.getId());

        assertEquals(List.of("U1"), lastRecipients());
        assertEquals("/events/" + event.getId() + "/feedback", notifications.sent.getLast().notification().url());
        assertEquals("OPEN_SURVEY", audit.entries.getLast().action());
        service.save(organizer, event.getId(), questions.subList(0, 1));
        assertEquals(FeedbackState.OPEN, service.form(alice, event.getId()).state());
    }

    @Test
    void checkedInParticipantAnswersOnceWhileOpen() {
        service.save(organizer, event.getId(), questions);
        List<List<String>> answers = List.of(List.of("5"), List.of("點心"));
        openAfterEnd();

        assertEquals(FeedbackState.NOT_ELIGIBLE, service.form(bob, event.getId()).state());
        assertThrows(ValidationException.class, () -> service.submit(bob, event.getId(), answers));
        assertThrows(ValidationException.class, () -> service.submit(organizer, event.getId(), answers));
        assertEquals(List.of(event), service.pending(alice));

        service.submit(alice, event.getId(), answers);

        assertEquals(FeedbackState.ANSWERED, service.form(alice, event.getId()).state());
        assertEquals(List.of(), service.pending(alice));
        assertThrows(ValidationException.class, () -> service.submit(alice, event.getId(), answers));
        assertEquals(1, service.report(organizer, event.getId()).responses().size());
    }

    @Test
    void closeAndReopenNotifiesOnlyThoseWhoHaveNotAnswered() {
        checkIn(bob);
        service.save(organizer, event.getId(), questions);
        openAfterEnd();
        assertEquals(List.of("U1", "U2"), lastRecipients());
        service.submit(alice, event.getId(), List.of(List.of("4"), List.of()));

        service.close(organizer, event.getId());

        assertEquals(FeedbackState.CLOSED, service.form(bob, event.getId()).state());
        assertEquals(List.of(), service.pending(bob));
        assertEquals("1 份回覆", audit.entries.getLast().detail());

        service.open(organizer, event.getId());

        assertEquals(List.of("U2"), lastRecipients());
        assertEquals(List.of(event), service.pending(bob));
    }

    @Test
    void questionsLockAfterFirstResponseAndRemoveDeletesResponses() {
        service.save(organizer, event.getId(), questions);
        service.save(organizer, event.getId(), questions.subList(0, 1));
        openAfterEnd();
        service.submit(alice, event.getId(), List.of(List.of("4")));

        ValidationException locked = assertThrows(ValidationException.class,
                () -> service.save(organizer, event.getId(), questions));
        assertEquals("已經有人填寫，不能修改題目", locked.getMessage());

        service.remove(organizer, event.getId());

        assertNull(service.report(organizer, event.getId()).survey());
        assertEquals(0, surveys.countResponses(event.getId()));
        assertEquals("1 份回覆", audit.entries.getLast().detail());
        assertThrows(NotFoundException.class, () -> service.remove(organizer, event.getId()));
    }

    @Test
    void exportListsEveryGuestWithAnswers() {
        service.save(organizer, event.getId(), questions);
        openAfterEnd();
        service.submit(alice, event.getId(), List.of(List.of("5"), List.of("點心", "講者")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        service.export(organizer, event.getId(), out);

        List<String> lines = out.toString(StandardCharsets.UTF_8).substring(1).lines().toList();
        assertEquals("學號,姓名,Email,報名時間,報到時間,報到方式,填答時間,1. 滿意度,2. 喜歡的部分", lines.get(0));
        assertEquals("2026-12-21 12:05,5,講者、點心", lines.get(1).split(",", 7)[6]);
        assertEquals(",,", lines.get(2).split(",", 7)[6]);
        assertEquals("EXPORT_FEEDBACK", audit.entries.getLast().action());
    }
}
