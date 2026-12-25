package koikoi.server.api;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import koikoi.core.event.CoverLayout;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventStatus;
import koikoi.core.event.EventView;
import koikoi.core.event.Registration;
import koikoi.core.profile.CertificateState;
import koikoi.core.service.CertificateService;
import koikoi.core.service.EventFinder;
import koikoi.core.service.EventService;
import koikoi.core.service.SurveyService;
import koikoi.core.service.UnitService;
import koikoi.core.survey.FeedbackState;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.User;

/** 瀏覽活動與單位（BRW），除了用一句話找活動都不需登入。這裡的回應型別也給其他 API 共用。 */
@RestController
@RequestMapping("/api")
public class BrowseApi {
    private final EventService events;
    private final EventFinder finder;
    private final UnitService units;
    private final SurveyService surveys;
    private final CertificateService certificates;
    private final Clock clock;

    public BrowseApi(EventService events, EventFinder finder, UnitService units, SurveyService surveys,
            CertificateService certificates, Clock clock) {
        this.events = events;
        this.finder = finder;
        this.units = units;
        this.surveys = surveys;
        this.certificates = certificates;
        this.clock = clock;
    }

    @GetMapping("/events")
    public List<EventSummary> events(@RequestParam(required = false) String q,
            @RequestParam(required = false) String unitId,
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDateTime now = LocalDateTime.now(clock);
        return events.search(q, unitId, category, from, to).stream().map(e -> EventSummary.of(e, now)).toList();
    }

    /** 用 POST：會消耗每日次數，要有 CSRF 保護。 */
    @PostMapping("/events/search")
    public List<EventSummary> search(User me, @RequestBody SearchInput input) {
        LocalDateTime now = LocalDateTime.now(clock);
        return finder.find(me, input.q()).stream().map(e -> EventSummary.of(e, now)).toList();
    }

    @GetMapping("/categories")
    public List<CategoryInfo> categories() {
        return Arrays.stream(EventCategory.values()).map(c -> new CategoryInfo(c, c.getLabel())).toList();
    }

    @GetMapping("/events/{eventId}")
    public EventDetail event(User me, @PathVariable String eventId) {
        EventView v = events.view(me, eventId);
        return EventDetail.of(v, LocalDateTime.now(clock), surveys.stateFor(me, v.event(), v.registration()),
                certificates.stateFor(v.registration()));
    }

    @GetMapping("/units")
    public List<UnitInfo> units() {
        return units.active().stream().map(UnitInfo::of).toList();
    }

    @GetMapping("/units/{unitId}")
    public UnitEvents unit(@PathVariable String unitId) {
        Unit unit = units.find(unitId);
        return UnitEvents.of(unit, events.publicEventsOf(unit), LocalDateTime.now(clock));
    }

    public record SearchInput(String q) {
    }

    public record UnitRef(String id, String name, String color) {
        static UnitRef of(Unit u) {
            return new UnitRef(u.getId(), u.getName(), u.getColor());
        }
    }

    public record UnitInfo(String id, String name, String color, UnitType type, String typeLabel, String description,
            boolean active) {
        static UnitInfo of(Unit u) {
            return new UnitInfo(u.getId(), u.getName(), u.getColor(), u.getType(), u.getType().getLabel(),
                    u.getDescription(), u.isActive());
        }
    }

    public record EventSummary(String id, String title, UnitRef unit, String location, LocalDateTime startTime,
            LocalDateTime endTime, int capacity, int registered, int checkedIn, int remaining,
            BigDecimal creditHours, boolean inviteOnly, EventStatus status, String statusLabel,
            EventCategory category, String categoryLabel, String imageId, String coverColor) {
        static EventSummary of(Event e, LocalDateTime now) {
            EventStatus status = e.statusAt(now);
            return new EventSummary(e.getId(), e.getTitle(), UnitRef.of(e.getUnit()), e.getLocation(),
                    e.getStartTime(), e.getEndTime(), e.getCapacity(), e.registeredCount(), e.checkedInCount(),
                    e.remainingSeats(), e.getCreditHours(), e.isInviteOnly(), status, status.getLabel(),
                    e.getCategory(), e.getCategory().getLabel(), e.getImageId(), e.getCoverColor());
        }
    }

    public record CategoryInfo(EventCategory id, String label) {
    }

    /**
     * {@code inviteCode} 只給主辦者，其他人是 null。{@code feedback}、{@code certificate} 只在活動頁計算：
     * 沒有問卷、沒報到或活動還沒結束為 null。
     */
    public record EventDetail(@JsonUnwrapped EventSummary summary, String description, String bannerId,
            CoverLayout coverLayout, String inviteCode, boolean canManage, MyRegistration registration,
            boolean canRegister, boolean canCancel, FeedbackState feedback, CertificateState certificate) {
        static EventDetail of(EventView v, LocalDateTime now) {
            return of(v, now, null, null);
        }

        static EventDetail of(EventView v, LocalDateTime now, FeedbackState feedback, CertificateState certificate) {
            Registration r = v.registration();
            return new EventDetail(EventSummary.of(v.event(), now), v.event().getDescription(),
                    v.event().getBannerId(), v.event().getCoverLayout(),
                    v.canManage() ? v.event().getInviteCode() : null, v.canManage(),
                    r == null ? null : new MyRegistration(r.isActive(), r.getRegisteredAt(), r.getCheckedInAt()),
                    v.canRegister(), v.canCancel(), feedback, certificate);
        }
    }

    public record MyRegistration(boolean active, LocalDateTime registeredAt, LocalDateTime checkedInAt) {
    }

    public record UnitEvents(UnitInfo unit, List<EventSummary> events) {
        static UnitEvents of(Unit unit, List<Event> events, LocalDateTime now) {
            return new UnitEvents(UnitInfo.of(unit), events.stream().map(e -> EventSummary.of(e, now)).toList());
        }
    }
}
