package koikoi.server.api;

import java.time.Instant;
import java.time.LocalDateTime;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.checkin.RollingCode;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.service.CheckInService;
import koikoi.core.user.User;

/** 報到碼與掃描頁使用的 JSON API（規格 12.3）。錯誤格式見 {@link ApiExceptionHandler}。 */
@RestController
@RequestMapping("/api")
public class CheckInApi {
    private final CheckInService checkIns;

    public CheckInApi(CheckInService checkIns) {
        this.checkIns = checkIns;
    }

    /** 目前的報到碼；{@code refreshIn} 秒後換下一個。 */
    @GetMapping("/ticket/code")
    public TicketCode ticketCode(User me) {
        return new TicketCode(checkIns.currentCode(me), RollingCode.secondsUntilNextStep(Instant.now()));
    }

    /** 掃描報到（{@code code}）或以學號手動報到（{@code studentId}）。 */
    @PostMapping("/events/{eventId}/check-ins")
    public CheckInResult checkIn(User me, @PathVariable String eventId, @RequestBody CheckInRequest request) {
        Registration registration = request.code() != null
                ? checkIns.scan(me, eventId, request.code())
                : checkIns.manual(me, eventId, request.studentId());
        return CheckInResult.of(registration);
    }

    @DeleteMapping("/events/{eventId}/check-ins/{userId}")
    public ResponseEntity<Void> undo(User me, @PathVariable String eventId, @PathVariable String userId,
            @RequestParam String reason) {
        checkIns.undo(me, eventId, userId, reason);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/events/{eventId}/check-ins/count")
    public Counts count(User me, @PathVariable String eventId) {
        Event event = checkIns.checkInEvent(me, eventId);
        return new Counts(event.checkedInCount(), event.registeredCount());
    }

    public record TicketCode(String code, int refreshIn) {
    }

    public record CheckInRequest(String code, String studentId) {
    }

    public record Counts(int checkedIn, int registered) {
    }

    /** 成功時顯示姓名與學號，以及目前報到人數 / 報名人數。 */
    public record CheckInResult(String name, String studentId, LocalDateTime checkedInAt, int checkedIn,
            int registered, String avatarId) {
        static CheckInResult of(Registration r) {
            Event event = r.getEvent();
            return new CheckInResult(r.getStudent().getName(), r.getStudent().getStudentId(), r.getCheckedInAt(),
                    event.checkedInCount(), event.registeredCount(), r.getStudent().getAvatarId());
        }
    }
}
