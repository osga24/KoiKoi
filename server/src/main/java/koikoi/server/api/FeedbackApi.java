package koikoi.server.api;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.event.Event;
import koikoi.core.service.EventService;
import koikoi.core.service.SurveyService;
import koikoi.core.survey.FeedbackState;
import koikoi.core.survey.Question;
import koikoi.core.survey.QuestionResult;
import koikoi.core.survey.Survey;
import koikoi.core.user.User;
import koikoi.server.api.BrowseApi.EventDetail;
import koikoi.server.api.BrowseApi.EventSummary;

/** 活動回饋問卷（FBK）：參加者填寫，主辦者編輯題目、看統計。CSV 匯出在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api")
public class FeedbackApi {
    private final SurveyService surveys;
    private final EventService events;
    private final Clock clock;

    public FeedbackApi(SurveyService surveys, EventService events, Clock clock) {
        this.surveys = surveys;
        this.events = events;
        this.clock = clock;
    }

    @GetMapping("/events/{eventId}/feedback")
    public FeedbackForm form(User me, @PathVariable String eventId) {
        SurveyService.Form f = surveys.form(me, eventId);
        Event e = f.event();
        return new FeedbackForm(EventSummary.of(e, LocalDateTime.now(clock)), f.survey().getQuestions(),
                f.state(), f.state().getLabel());
    }

    @PostMapping("/events/{eventId}/feedback")
    public ResponseEntity<Void> submit(User me, @PathVariable String eventId, @RequestBody AnswersInput in) {
        surveys.submit(me, eventId, in.answers());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me/feedback")
    public List<EventSummary> pending(User me) {
        LocalDateTime now = LocalDateTime.now(clock);
        return surveys.pending(me).stream().map(e -> EventSummary.of(e, now)).toList();
    }

    @GetMapping("/manage/events/{eventId}/feedback")
    public FeedbackReport report(User me, @PathVariable String eventId) {
        SurveyService.Report r = surveys.report(me, eventId);
        Event e = r.event();
        Survey s = r.survey();
        return new FeedbackReport(EventDetail.of(events.view(me, eventId), LocalDateTime.now(clock)),
                s == null ? null : new SurveyInfo(s.getQuestions(), !r.responses().isEmpty(), s.getOpenedAt(),
                        s.getClosedAt(), s.isRequiredForCertificate()),
                r.responses().size(), e.checkedInCount(), s == null ? List.of() : s.summarize(r.responses()));
    }

    @PutMapping("/manage/events/{eventId}/feedback")
    public FeedbackReport save(User me, @PathVariable String eventId, @RequestBody QuestionsInput in) {
        surveys.save(me, eventId, in.questions());
        return report(me, eventId);
    }

    @PostMapping("/manage/events/{eventId}/feedback/open")
    public FeedbackReport open(User me, @PathVariable String eventId) {
        surveys.open(me, eventId);
        return report(me, eventId);
    }

    @PostMapping("/manage/events/{eventId}/feedback/close")
    public FeedbackReport close(User me, @PathVariable String eventId) {
        surveys.close(me, eventId);
        return report(me, eventId);
    }

    @PutMapping("/manage/events/{eventId}/feedback/certificate")
    public FeedbackReport requireForCertificate(User me, @PathVariable String eventId,
            @RequestBody CertificateInput in) {
        surveys.requireForCertificate(me, eventId, in.required());
        return report(me, eventId);
    }

    @DeleteMapping("/manage/events/{eventId}/feedback")
    public ResponseEntity<Void> remove(User me, @PathVariable String eventId) {
        surveys.remove(me, eventId);
        return ResponseEntity.noContent().build();
    }

    public record FeedbackForm(EventSummary event, List<Question> questions, FeedbackState state,
            String stateLabel) {
    }

    /**
     * {@code locked}：已有人填寫，不能改題目。{@code openedAt} 為 null 表示還沒開放過；
     * 有 {@code closedAt} 表示已停止。{@code requiredForCertificate}：填完問卷才能取得參與證明。
     */
    public record SurveyInfo(List<Question> questions, boolean locked, LocalDateTime openedAt,
            LocalDateTime closedAt, boolean requiredForCertificate) {
    }

    /** {@code survey} 為 null 表示還沒有問卷；{@code eligible} 是報到人數。 */
    public record FeedbackReport(EventDetail event, SurveyInfo survey, int responses, int eligible,
            List<QuestionResult> results) {
    }

    public record AnswersInput(List<List<String>> answers) {
    }

    public record QuestionsInput(List<Question> questions) {
    }

    public record CertificateInput(boolean required) {
    }
}
