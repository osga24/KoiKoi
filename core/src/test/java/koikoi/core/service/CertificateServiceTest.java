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

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.profile.Certificate;
import koikoi.core.profile.CertificateState;
import koikoi.core.support.InMemoryEventRepository;
import koikoi.core.support.InMemoryRegistrationRepository;
import koikoi.core.support.InMemorySurveyRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InMemoryUserRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.support.RecordingNotificationChannel;
import koikoi.core.survey.Question;
import koikoi.core.survey.QuestionType;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class CertificateServiceTest {
    final MutableClock clock = new MutableClock(T0);
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryUserRepository users = new InMemoryUserRepository();
    final InMemoryRegistrationRepository registrations = new InMemoryRegistrationRepository();
    final InMemoryEventRepository events = new InMemoryEventRepository(registrations);
    final InMemorySurveyRepository surveys = new InMemorySurveyRepository();
    final RecordingAuditLog audit = new RecordingAuditLog();
    final EventService eventService = new EventService(events, units, registrations, new InlineTransactionRunner(),
            audit, new RecordingNotificationChannel(), clock);
    final SurveyService surveyService = new SurveyService(surveys, events, registrations,
            new InlineTransactionRunner(), audit, new RecordingNotificationChannel(), clock);
    final CertificateService service = new CertificateService(registrations, surveys, users, clock);

    final Unit club = unit("D1", "吉他社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Student alice = student("U1", "B11234567");
    final Student bob = student("U2", "B11234568");
    Event event;

    @BeforeEach
    void setUp() {
        units.save(club);
        users.save(alice);
        users.save(bob);
        event = eventService.create(organizer, "D1", details(T0.plusDays(1), 10));
        eventService.register(alice, event.getId(), null);
        eventService.register(bob, event.getId(), null);
        Registration r = registration(alice);
        r.checkIn(organizer, CheckInType.MANUAL, event.getStartTime());
        registrations.save(r);
    }

    Registration registration(Student student) {
        return registrations.findByStudent(student).getFirst();
    }

    @Test
    void attendeeGetsSameCertificateAfterEventEnds() {
        clock.set(event.getStartTime().plusMinutes(10));
        assertNull(service.stateFor(registration(alice)));
        assertThrows(ValidationException.class, () -> service.issue(alice, event.getId()));

        clock.set(event.getEndTime());
        assertEquals(CertificateState.AVAILABLE, service.stateFor(registration(alice)));
        assertNull(service.stateFor(registration(bob)));
        assertThrows(ValidationException.class, () -> service.issue(bob, event.getId()));
        assertThrows(ValidationException.class, () -> service.issue(organizer, event.getId()));

        Certificate first = service.issue(alice, event.getId());
        assertEquals(first, service.issue(alice, event.getId()));
        assertEquals("U1", first.userId());
        assertEquals(event.getEndTime(), first.issuedAt());
    }

    @Test
    void organizerCanRequireFeedbackFirst() {
        surveyService.save(organizer, event.getId(), List.of(new Question(QuestionType.RATING, "滿意度", true, List.of())));
        Staff rival = organizerOf(staff("U7", "dance"), unit("D2", "熱舞社"));
        assertThrows(PermissionDeniedException.class,
                () -> surveyService.requireForCertificate(rival, event.getId(), true));
        surveyService.requireForCertificate(organizer, event.getId(), true);
        assertEquals("SET_SURVEY_CERTIFICATE", audit.entries.getLast().action());
        assertEquals("需填寫", audit.entries.getLast().detail());

        clock.set(event.getEndTime());
        assertEquals(CertificateState.NEEDS_FEEDBACK, service.stateFor(registration(alice)));
        ValidationException blocked = assertThrows(ValidationException.class,
                () -> service.issue(alice, event.getId()));
        assertEquals("填寫回饋問卷後才能取得參與證明", blocked.getMessage());

        surveyService.open(organizer, event.getId());
        surveyService.submit(alice, event.getId(), List.of(List.of("5")));
        assertEquals(CertificateState.AVAILABLE, service.stateFor(registration(alice)));
        service.issue(alice, event.getId());
    }

    @Test
    void verifyFollowsCheckIn() {
        clock.set(event.getEndTime());
        String code = service.issue(alice, event.getId()).code();

        CertificateService.Verification ok = service.verify(code);
        assertTrue(ok.valid());
        assertEquals(alice, ok.registration().getStudent());

        Registration r = registration(alice);
        r.undoCheckIn(organizer, "誤報到");
        registrations.save(r);
        assertFalse(service.verify(code).valid());
        assertThrows(NotFoundException.class, () -> service.verify("nope"));
    }
}
