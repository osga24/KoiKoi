package koikoi.server.api;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.event.CheckInType;
import koikoi.core.event.EventDetails;
import koikoi.core.event.Registration;
import koikoi.core.service.EventService;
import koikoi.core.service.UnitService;
import koikoi.core.user.User;
import koikoi.server.api.BrowseApi.EventDetail;
import koikoi.server.api.BrowseApi.UnitEvents;

/** 主辦者管理活動（EVT）：主辦者看到自己的單位，管理員看到全部。名單 CSV 在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api/manage")
public class ManageApi {
    private final EventService events;
    private final UnitService units;
    private final Clock clock;

    public ManageApi(EventService events, UnitService units, Clock clock) {
        this.events = events;
        this.units = units;
        this.clock = clock;
    }

    @GetMapping("/units")
    public List<UnitEvents> units(User me) {
        LocalDateTime now = LocalDateTime.now(clock);
        return units.managedUnits(me).stream().map(u -> UnitEvents.of(u, events.eventsOf(u), now)).toList();
    }

    @PostMapping("/events")
    public EventDetail create(User me, @RequestBody EventInput input) {
        return detail(me, events.create(me, input.unitId(), input.details()).getId());
    }

    @PutMapping("/events/{eventId}")
    public EventDetail edit(User me, @PathVariable String eventId, @RequestBody EventInput input) {
        events.edit(me, eventId, input.details());
        return detail(me, eventId);
    }

    @PostMapping("/events/{eventId}/cancel")
    public EventDetail cancel(User me, @PathVariable String eventId) {
        events.cancelEvent(me, eventId);
        return detail(me, eventId);
    }

    @GetMapping("/events/{eventId}/guests")
    public GuestList guests(User me, @PathVariable String eventId) {
        List<Guest> guests = events.guests(me, eventId).stream().map(Guest::of).toList();
        return new GuestList(detail(me, eventId), guests);
    }

    private EventDetail detail(User me, String eventId) {
        return EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock));
    }

    /** 建立時帶 {@code unitId}；編輯時忽略。 */
    public record EventInput(String unitId, String title, String description, String location,
            LocalDateTime startTime, LocalDateTime endTime, Integer capacity, BigDecimal creditHours) {
        EventDetails details() {
            return new EventDetails(title, description, location, startTime, endTime,
                    capacity == null ? 0 : capacity, creditHours);
        }
    }

    public record GuestList(EventDetail event, List<Guest> guests) {
    }

    public record Guest(String userId, String studentId, String name, String email, LocalDateTime registeredAt,
            LocalDateTime checkedInAt, CheckInType checkInType, String checkInLabel) {
        static Guest of(Registration r) {
            CheckInType type = r.getCheckInType();
            return new Guest(r.getStudent().getId(), r.getStudent().getStudentId(), r.getStudent().getName(),
                    r.getStudent().getEmail(), r.getRegisteredAt(), r.getCheckedInAt(), type,
                    type == null ? null : type.getLabel());
        }
    }
}
