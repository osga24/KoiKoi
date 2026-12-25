package koikoi.server.api;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;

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
import koikoi.core.profile.CertificateState;
import koikoi.core.profile.ParticipationSummary;
import koikoi.core.service.AuthService;
import koikoi.core.service.CertificateService;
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
    private final CertificateService certificates;
    private final Clock clock;

    public MeApi(EventService events, AuthService auth, Images images, CertificateService certificates, Clock clock) {
        this.events = events;
        this.auth = auth;
        this.images = images;
        this.certificates = certificates;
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
        return new Profile(s.totalCount(), s.totalHours(), s.thisSemesterCount(),
                // shortcut: 每筆已結束的紀錄各查一次問卷（N+1），紀錄上百筆變慢時改成一次查出
                SemesterRecord.of(s, certificates::stateFor),
                s.absent().stream().map(r -> ProfileEvent.of(r, null)).toList());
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
                s.totalCount(), s.totalHours(), s.thisSemesterCount(), SemesterRecord.of(s, r -> null));
    }

    /** 取得參與證明（已經取得過就是同一張）；沒報到、活動還沒結束或還沒填必要的回饋問卷都是 422。 */
    @PostMapping("/events/{eventId}/certificate")
    public CertificateView issueCertificate(User me, @PathVariable String eventId) {
        return certificate(certificates.issue(me, eventId).code());
    }

    /** 驗證參與證明（不需登入）：學號遮住中間，報到被撤銷、取消報名或活動取消時 {@code valid} 為 false。 */
    @GetMapping("/certificates/{code}")
    public CertificateView certificate(@PathVariable String code) {
        CertificateService.Verification v = certificates.verify(code);
        Registration r = v.registration();
        return new CertificateView(v.certificate().code(), v.certificate().issuedAt(), v.valid(),
                r.getStudent().getName(), mask(r.getStudent().getStudentId()),
                EventSummary.of(r.getEvent(), LocalDateTime.now(clock)), r.getCheckedInAt());
    }

    /** 只留前 3 碼和後 2 碼，看得出是哪位同學，網址外流也拿不到完整學號。 */
    static String mask(String studentId) {
        int n = studentId.length();
        return n <= 5 ? studentId : studentId.substring(0, 3) + "*".repeat(n - 5) + studentId.substring(n - 2);
    }

    public record CertificateView(String code, LocalDateTime issuedAt, boolean valid, String name, String studentId,
            EventSummary event, LocalDateTime checkedInAt) {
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

    /** @param certificate 每筆紀錄的參與證明狀態；公開個人檔案一律給 null */
    public record SemesterRecord(String semester, int count, BigDecimal hours, List<ProfileEvent> events) {
        static List<SemesterRecord> of(ParticipationSummary s, Function<Registration, CertificateState> certificate) {
            return s.semesters().stream().map(g -> new SemesterRecord(g.semester().toString(), g.count(), g.hours(),
                    g.registrations().stream().map(r -> ProfileEvent.of(r, certificate.apply(r))).toList())).toList();
        }
    }

    /** {@code certificate} 只有本人的參與紀錄會算，同活動頁的 {@code EventDetail.certificate}。 */
    public record ProfileEvent(String id, String title, String unitName, LocalDateTime startTime,
            BigDecimal creditHours, CertificateState certificate) {
        static ProfileEvent of(Registration r, CertificateState certificate) {
            var e = r.getEvent();
            return new ProfileEvent(e.getId(), e.getTitle(), e.getUnit().getName(), e.getStartTime(),
                    e.getCreditHours(), certificate);
        }
    }
}
