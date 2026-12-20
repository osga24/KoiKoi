package koikoi.server.api;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.event.CheckInType;
import koikoi.core.event.CoverLayout;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventDetails;
import koikoi.core.event.Registration;
import koikoi.core.exception.ValidationException;
import koikoi.core.service.EventService;
import koikoi.core.service.UnitService;
import koikoi.core.user.Action;
import koikoi.core.user.User;
import koikoi.server.ai.AiApi.ImageRef;
import koikoi.server.ai.Images;
import koikoi.server.api.BrowseApi.EventDetail;
import koikoi.server.api.BrowseApi.UnitEvents;

/** 主辦者管理活動（EVT）：主辦者看到自己的單位，管理員看到全部。名單 CSV 在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api/manage")
public class ManageApi {
    private final EventService events;
    private final UnitService units;
    private final Images images;
    private final Clock clock;

    public ManageApi(EventService events, UnitService units, Images images, Clock clock) {
        this.events = events;
        this.units = units;
        this.images = images;
        this.clock = clock;
    }

    @GetMapping("/units")
    public List<UnitEvents> units(User me) {
        LocalDateTime now = LocalDateTime.now(clock);
        return units.managedUnits(me).stream().map(u -> UnitEvents.of(u, events.eventsOf(u), now)).toList();
    }

    @PostMapping("/events")
    public EventDetail create(User me, @RequestBody EventInput input) {
        requireImage(me, input.imageId(), null);
        requireImage(me, input.bannerId(), null);
        return detail(me, events.create(me, input.unitId(), input.details()).getId());
    }

    @PutMapping("/events/{eventId}")
    public EventDetail edit(User me, @PathVariable String eventId, @RequestBody EventInput input) {
        Event current = events.find(eventId);
        requireImage(me, input.imageId(), current.getImageId());
        requireImage(me, input.bannerId(), current.getBannerId());
        events.edit(me, eventId, input.details());
        return detail(me, eventId);
    }

    @PostMapping("/events/{eventId}/cancel")
    public EventDetail cancel(User me, @PathVariable String eventId) {
        events.cancelEvent(me, eventId);
        return detail(me, eventId);
    }

    /** 主辦者自己的活動圖片；瀏覽器會先縮小、轉成 JPEG 再送來。 */
    @PostMapping(path = "/images", consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE})
    public ImageRef upload(User me, @RequestParam String unitId, InputStream body) throws IOException {
        me.require(Action.EDIT_EVENT, units.find(unitId));
        images.requireQuota(me.getId());
        return new ImageRef(images.save(me.getId(), Images.read(body)));
    }

    @GetMapping("/events/{eventId}/guests")
    public GuestList guests(User me, @PathVariable String eventId) {
        List<Guest> guests = events.guests(me, eventId).stream().map(Guest::of).toList();
        return new GuestList(detail(me, eventId), guests);
    }

    /** 只能用自己新增的圖片，或活動原本的圖片。 */
    private void requireImage(User me, String imageId, String current) {
        if (imageId != null && !imageId.equals(current) && !images.ownedBy(imageId, me.getId())) {
            throw new ValidationException("圖片已失效，請重新選擇");
        }
    }

    private EventDetail detail(User me, String eventId) {
        return EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock));
    }

    /**
     * 建立時帶 {@code unitId}；編輯時忽略。{@code imageId} 為 null 表示沒有圖片，
     * {@code bannerId} 為 null 表示沒有橫幅，{@code coverColor} 為 null 表示用單位代表色，
     * {@code inviteCode} 為 null 表示公開活動，{@code category} 為 null 表示「其他」。
     */
    public record EventInput(String unitId, String title, String description, String location,
            LocalDateTime startTime, LocalDateTime endTime, Integer capacity, BigDecimal creditHours,
            String imageId, String bannerId, String coverColor, CoverLayout coverLayout, String inviteCode,
            EventCategory category) {
        EventDetails details() {
            return new EventDetails(title, description, location, startTime, endTime,
                    capacity == null ? 0 : capacity, creditHours, imageId, bannerId, coverColor,
                    coverLayout, inviteCode, category);
        }
    }

    public record GuestList(EventDetail event, List<Guest> guests) {
    }

    public record Guest(String userId, String studentId, String name, String email, LocalDateTime registeredAt,
            LocalDateTime checkedInAt, CheckInType checkInType, String checkInLabel, String avatarId) {
        static Guest of(Registration r) {
            CheckInType type = r.getCheckInType();
            return new Guest(r.getStudent().getId(), r.getStudent().getStudentId(), r.getStudent().getName(),
                    r.getStudent().getEmail(), r.getRegisteredAt(), r.getCheckedInAt(), type,
                    type == null ? null : type.getLabel(), r.getStudent().getAvatarId());
        }
    }
}
