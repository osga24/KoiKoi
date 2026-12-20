package koikoi.server.api;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.event.Registration;
import koikoi.core.profile.ParticipationSummary;
import koikoi.core.service.AuthService;
import koikoi.core.service.EventService;
import koikoi.core.user.User;
import koikoi.server.ai.Images;
import koikoi.server.api.AuthApi.Me;
import koikoi.server.api.BrowseApi.EventDetail;
import koikoi.server.api.BrowseApi.EventSummary;

/** 報名（REG）與個人檔案（PRF）。CSV 匯出在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api")
public class MeApi {
    private final EventService events;
    private final AuthService auth;
    private final Images images;
    private final Clock clock;

    public MeApi(EventService events, AuthService auth, Images images, Clock clock) {
        this.events = events;
        this.auth = auth;
        this.images = images;
        this.clock = clock;
    }

    @PostMapping("/events/{eventId}/registration")
    public EventDetail register(User me, @PathVariable String eventId,
            @RequestBody(required = false) RegistrationInput input) {
        events.register(me, eventId, input == null ? null : input.inviteCode());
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
        return new Profile(s.totalCount(), s.totalHours(), s.thisSemesterCount(), SemesterRecord.of(s),
                s.absent().stream().map(ProfileEvent::of).toList());
    }

    @PutMapping("/me")
    public Me updateProfile(User me, @RequestBody ProfileInput input) {
        auth.updateProfile(me, input.name(), input.bio(), input.publicProfile(), input.handle());
        return Me.of(me);
    }

    /** 頭貼；瀏覽器會先裁成正方形、轉成 JPEG 再送來。換掉的舊圖由 {@link Images#save} 之後清掉。 */
    @PutMapping(path = "/me/avatar", consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE})
    public Me uploadAvatar(User me, InputStream body) throws IOException {
        images.requireQuota(me.getId());
        auth.changeAvatar(me, images.save(me.getId(), Images.read(body)));
        return Me.of(me);
    }

    @DeleteMapping("/me/avatar")
    public Me removeAvatar(User me) {
        auth.changeAvatar(me, null);
        return Me.of(me);
    }

    /** 公開個人檔案（不需登入），用編號或自訂 ID 找：不含學號、缺席與私人活動。 */
    @GetMapping("/users/{key}")
    public PublicProfile publicProfile(@PathVariable String key) {
        User user = auth.publicProfile(key);
        ParticipationSummary s = events.publicParticipation(user);
        return new PublicProfile(user.getId(), user.getHandle(), user.getName(), user.getAvatarId(), user.getBio(),
                s.totalCount(), s.totalHours(), s.thisSemesterCount(), SemesterRecord.of(s));
    }

    /** 報名時的內容；公開活動可以不送。 */
    public record RegistrationInput(String inviteCode) {
    }

    public record MyEvent(EventSummary event, LocalDateTime checkedInAt) {
    }

    public record Profile(int totalCount, BigDecimal totalHours, int thisSemesterCount,
            List<SemesterRecord> semesters, List<ProfileEvent> absent) {
    }

    public record PublicProfile(String id, String handle, String name, String avatarId, String bio, int totalCount,
            BigDecimal totalHours, int thisSemesterCount, List<SemesterRecord> semesters) {
    }

    /** {@code handle} 空白表示不設定自訂 ID。 */
    public record ProfileInput(String name, String bio, boolean publicProfile, String handle) {
    }

    public record SemesterRecord(String semester, int count, BigDecimal hours, List<ProfileEvent> events) {
        static List<SemesterRecord> of(ParticipationSummary s) {
            return s.semesters().stream().map(g -> new SemesterRecord(g.semester().toString(), g.count(), g.hours(),
                    g.registrations().stream().map(ProfileEvent::of).toList())).toList();
        }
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
