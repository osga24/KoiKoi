package koikoi.server.api;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import koikoi.core.event.Event;
import koikoi.core.event.EventStatus;
import koikoi.core.event.EventView;
import koikoi.core.event.Registration;
import koikoi.core.service.EventService;
import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.User;

/** 瀏覽活動與單位（BRW），不需登入。這裡的回應型別也給其他 API 共用。 */
@RestController
@RequestMapping("/api")
public class BrowseApi {
    private final EventService events;
    private final UnitService units;
    private final Clock clock;

    public BrowseApi(EventService events, UnitService units, Clock clock) {
        this.events = events;
        this.units = units;
        this.clock = clock;
    }

    @GetMapping("/events")
    public List<EventSummary> events(@RequestParam(required = false) String q,
            @RequestParam(required = false) String unitId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDateTime now = LocalDateTime.now(clock);
        return events.search(q, unitId, from, to).stream().map(e -> EventSummary.of(e, now)).toList();
    }

    @GetMapping("/events/{eventId}")
    public EventDetail event(User me, @PathVariable String eventId) {
        return EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock));
    }

    @GetMapping("/units")
    public List<UnitInfo> units() {
        return units.active().stream().map(UnitInfo::of).toList();
    }

    @GetMapping("/units/{unitId}")
    public UnitEvents unit(@PathVariable String unitId) {
        Unit unit = units.find(unitId);
        return UnitEvents.of(unit, events.eventsOf(unit), LocalDateTime.now(clock));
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
            BigDecimal creditHours, EventStatus status, String statusLabel) {
        static EventSummary of(Event e, LocalDateTime now) {
            EventStatus status = e.statusAt(now);
            return new EventSummary(e.getId(), e.getTitle(), UnitRef.of(e.getUnit()), e.getLocation(),
                    e.getStartTime(), e.getEndTime(), e.getCapacity(), e.registeredCount(), e.checkedInCount(),
                    e.remainingSeats(), e.getCreditHours(), status, status.getLabel());
        }
    }

    public record EventDetail(@JsonUnwrapped EventSummary summary, String description, String imageId,
            boolean canManage, MyRegistration registration, boolean canRegister, boolean canCancel) {
        static EventDetail of(EventView v, LocalDateTime now) {
            Registration r = v.registration();
            return new EventDetail(EventSummary.of(v.event(), now), v.event().getDescription(),
                    v.event().getImageId(), v.canManage(),
                    r == null ? null : new MyRegistration(r.isActive(), r.getRegisteredAt(), r.getCheckedInAt()),
                    v.canRegister(), v.canCancel());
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
