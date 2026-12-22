package koikoi.core.service;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.event.Event;
import koikoi.core.event.EventDetails;
import koikoi.core.exception.DeliveryException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.search.EventMatcher;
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

/** T0 是 2026-12-20（週日）。 */
class EventFinderTest {
    /** 記下被問了什麼，回傳事先設好的編號。 */
    static class FakeMatcher implements EventMatcher {
        final List<String> topics = new ArrayList<>();
        List<String> sent = List.of();
        List<String> reply = List.of();
        boolean available = true;

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public List<String> match(String topic, List<Event> candidates) {
            topics.add(topic);
            sent = candidates.stream().map(Event::getId).toList();
            return reply;
        }
    }

    final MutableClock clock = new MutableClock(T0);
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryRegistrationRepository registrations = new InMemoryRegistrationRepository();
    final EventService events = new EventService(new InMemoryEventRepository(registrations), units, registrations,
            new InlineTransactionRunner(), new RecordingAuditLog(), new RecordingNotificationChannel(), clock);
    final FakeMatcher matcher = new FakeMatcher();
    final EventFinder finder = new EventFinder(events, matcher, clock, 2);

    final Unit club = unit("D1", "吉他社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Student alice = student("U1", "B11234567");
    final Student bob = student("U2", "B11234568");
    String monday;
    String friday;
    String secret;

    @BeforeEach
    void setUp() {
        units.save(club);
        friday = create("指彈吉他", T0.plusDays(5), null, null);
        monday = create("急救訓練", T0.plusDays(1), BigDecimal.TWO, null);
        secret = create("內部複訓", T0.plusDays(1), BigDecimal.ONE, "CPR2026");
    }

    @Test
    void dateAndCreditNeedNoMatcher() {
        matcher.available = false;
        assertEquals(List.of(monday), find("下週可以拿時數的活動"));
        assertEquals(List.of(monday, friday), find("下週有什麼活動"));
        assertEquals(List.of(), find("後天的活動"));
        assertTrue(matcher.topics.isEmpty());
    }

    @Test
    void topicGoesToMatcherWithoutPrivateEvents() {
        matcher.reply = List.of(friday);
        assertEquals(List.of(friday), find("下週想學樂器"));
        assertEquals(List.of("想學樂器"), matcher.topics);
        assertEquals(List.of(monday, friday), matcher.sent);
    }

    @Test
    void unknownAndRepeatedIdsAreDroppedAndOrderIsByStartTime() {
        matcher.reply = List.of(friday, "E999", secret, monday, friday);
        assertEquals(List.of(monday, friday), find("新手適合的"));
    }

    @Test
    void matcherIsNotAskedWhenNothingFitsTheDate() {
        assertEquals(List.of(), find("後天想學樂器"));
        assertTrue(matcher.topics.isEmpty());
    }

    @Test
    void dailyLimitIsPerUserAndResetsNextDay() {
        find("樂器");
        find("樂器");
        assertThrows(ValidationException.class, () -> find("樂器"));
        // 不用 AI 的句子不受限制
        assertEquals(List.of(monday), find("明天的活動"));
        finder.find(bob, "樂器");
        assertEquals(3, matcher.topics.size());

        clock.advance(Duration.ofDays(1));
        find("樂器");
        assertEquals(4, matcher.topics.size());
    }

    @Test
    void rejectsVisitorsLongTextAndMissingAi() {
        assertThrows(PermissionDeniedException.class, () -> finder.find(null, "樂器"));
        assertThrows(ValidationException.class, () -> find("樂".repeat(101)));
        assertEquals(List.of(), find(" "));
        matcher.available = false;
        assertThrows(DeliveryException.class, () -> find("樂器"));
    }

    private List<String> find(String text) {
        return finder.find(alice, text).stream().map(Event::getId).toList();
    }

    private String create(String title, LocalDateTime start, BigDecimal hours, String inviteCode) {
        return events.create(organizer, "D1", new EventDetails(title, "說明", "EN101", start, start.plusHours(2), 10,
                hours, null, null, null, null, inviteCode, null)).getId();
    }
}
