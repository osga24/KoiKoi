package koikoi.server.api;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.event.Registration;
import koikoi.core.profile.ParticipationSummary;
import koikoi.core.service.EventService;
import koikoi.core.user.User;
import koikoi.server.api.BrowseApi.EventDetail;
import koikoi.server.api.BrowseApi.EventSummary;

/** 報名（REG）與個人檔案（PRF）。CSV 匯出在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api")
public class MeApi {
    private final EventService events;
    private final Clock clock;

    public MeApi(EventService events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    @PostMapping("/events/{eventId}/registration")
    public EventDetail register(User me, @PathVariable String eventId) {
        events.register(me, eventId);
        return EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock));
    }

    @DeleteMapping("/events/{eventId}/registration")
    public EventDetail cancel(User me, @PathVariable String eventId) {
        events.cancelRegistration(me, eventId);
        return EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock));
    }

    @GetMapping("/me/events")
    public List<MyEvent> myEvents(User me) {
        LocalDateTime now = LocalDateTime.now(clock);
        return events.myEvents(me).stream()
                .map(r -> new MyEvent(EventSummary.of(r.getEvent(), now), r.getCheckedInAt()))
                .toList();
    }

    @GetMapping("/me/profile")
    public Profile profile(User me) {
        ParticipationSummary s = events.participation(me);
        return new Profile(s.totalCount(), s.totalHours(), s.thisSemesterCount(),
                s.semesters().stream().map(g -> new SemesterRecord(g.semester().toString(), g.count(), g.hours(),
                        g.registrations().stream().map(ProfileEvent::of).toList())).toList(),
                s.absent().stream().map(ProfileEvent::of).toList());
    }

    public record MyEvent(EventSummary event, LocalDateTime checkedInAt) {
    }

    public record Profile(int totalCount, BigDecimal totalHours, int thisSemesterCount,
            List<SemesterRecord> semesters, List<ProfileEvent> absent) {
    }

    public record SemesterRecord(String semester, int count, BigDecimal hours, List<ProfileEvent> events) {
    }

    public record ProfileEvent(String id, String title, String unitName, LocalDateTime startTime,
            BigDecimal creditHours) {
        static ProfileEvent of(Registration r) {
            var e = r.getEvent();
            return new ProfileEvent(e.getId(), e.getTitle(), e.getUnit().getName(), e.getStartTime(),
                    e.getCreditHours());
        }
    }
}
