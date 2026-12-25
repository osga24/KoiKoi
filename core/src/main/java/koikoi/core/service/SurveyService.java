package koikoi.core.service;

import java.io.OutputStream;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import koikoi.core.audit.AuditLog;
import koikoi.core.csv.FeedbackExporter;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.ValidationException;
import koikoi.core.notify.Notification;
import koikoi.core.notify.NotificationChannel;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.SurveyRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.survey.FeedbackState;
import koikoi.core.survey.Question;
import koikoi.core.survey.Survey;
import koikoi.core.survey.SurveyResponse;
import koikoi.core.user.Action;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/**
 * 活動回饋問卷：主辦者建立、開放與停止、看統計與匯出，開放期間報到過的參加者填寫。
 * 改題目和填寫都先鎖住活動，題目不會在有人填寫的同時被換掉。
 */
public class SurveyService {
    private final SurveyRepository surveys;
    private final EventRepository events;
    private final RegistrationRepository registrations;
    private final TransactionRunner tx;
    private final AuditLog audit;
    private final NotificationChannel notifications;
    private final Clock clock;

    public SurveyService(SurveyRepository surveys, EventRepository events, RegistrationRepository registrations,
            TransactionRunner tx, AuditLog audit, NotificationChannel notifications, Clock clock) {
        this.surveys = surveys;
        this.events = events;
        this.registrations = registrations;
        this.tx = tx;
        this.audit = audit;
        this.notifications = notifications;
        this.clock = clock;
    }

    /**
     * 活動頁：這位使用者的填寫狀態；沒有問卷為 null。
     *
     * @param user         未登入為 null
     * @param registration 這位使用者的報名紀錄；沒報名或未登入為 null
     */
    public FeedbackState stateFor(User user, Event event, Registration registration) {
        return surveys.findById(event.getId())
                .map(s -> s.stateFor(event, registration,
                        registration != null && surveys.hasAnswered(event.getId(), user.getId())))
                .orElse(null);
    }

    /** 填寫頁：問卷與這位使用者的狀態；沒有問卷時丟出 {@link NotFoundException}。 */
    public Form form(User user, String eventId) {
        Event event = events.findById(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
        Survey survey = require(eventId);
        Registration registration = user instanceof Student student
                ? registrations.findByStudent(student).stream()
                        .filter(r -> r.getEvent().getId().equals(eventId))
                        .findFirst().orElse(null)
                : null;
        return new Form(event, survey, stateFor(user, event, registration));
    }

    public void submit(User user, String eventId, List<List<String>> answers) {
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            Survey survey = require(eventId);
            Registration registration = user instanceof Student student
                    ? event.registrationOf(student).orElse(null) : null;
            SurveyResponse response = survey.answer(event, registration,
                    surveys.hasAnswered(eventId, user.getId()), answers, now());
            if (!surveys.addResponse(response)) {
                throw new ValidationException(FeedbackState.ANSWERED.getLabel());
            }
        });
    }

    /** 我的活動：現在可以填寫的問卷，最近結束的在前；不是學生為空。 */
    public List<Event> pending(User user) {
        if (!(user instanceof Student student)) {
            return List.of();
        }
        return registrations.findByStudent(student).stream()
                .filter(r -> r.isActive() && r.isCheckedIn())
                .filter(r -> stateFor(user, r.getEvent(), r) == FeedbackState.OPEN)
                .map(Registration::getEvent)
                .sorted(Comparator.comparing(Event::getEndTime).reversed())
                .toList();
    }

    /** 統計報表；還沒有問卷時 {@code survey} 為 null。權限同報名名單。 */
    public Report report(User operator, String eventId) {
        Event event = events.findById(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
        operator.require(Action.VIEW_GUESTS, event.getUnit());
        Survey survey = surveys.findById(eventId).orElse(null);
        return new Report(event, survey, survey == null ? List.of() : surveys.findResponses(eventId));
    }

    /** 建立或整份取代題目，開放狀態不變；已經有人填寫時不能改。 */
    public Survey save(User operator, String eventId, List<Question> questions) {
        return tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            if (surveys.countResponses(eventId) > 0) {
                throw new ValidationException("已經有人填寫，不能修改題目");
            }
            Survey survey = surveys.findById(eventId).orElse(null);
            if (survey == null) {
                survey = Survey.of(event, questions, operator.getId(), now());
            } else {
                survey.edit(event, questions, operator.getId(), now());
            }
            surveys.save(survey);
            audit.append(operator, "SAVE_SURVEY", eventId, survey.getQuestions().size() + " 題");
            return survey;
        });
    }

    /** 開放填寫；commit 後推播通知還沒填的報到者，再次開放也一樣。 */
    public void open(User operator, String eventId) {
        Notice notice = tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            Survey survey = require(eventId);
            survey.open(event, now());
            surveys.save(survey);
            Set<String> answered = surveys.findResponses(eventId).stream()
                    .map(SurveyResponse::userId).collect(Collectors.toSet());
            List<Student> recipients = event.activeRegistrations().stream()
                    .filter(Registration::isCheckedIn)
                    .map(Registration::getStudent)
                    .filter(s -> !answered.contains(s.getId()))
                    .toList();
            audit.append(operator, "OPEN_SURVEY", eventId, "通知 " + recipients.size() + " 人");
            return new Notice(event, recipients);
        });
        if (!notice.recipients().isEmpty()) {
            Event event = notice.event();
            notifications.send(notice.recipients(), new Notification("填寫回饋：" + event.getTitle(),
                    event.getUnit().getName() + "想聽聽你對這場活動的想法", "/events/" + eventId + "/feedback"));
        }
    }

    /** 停止填寫，之後可以再開放。 */
    public void close(User operator, String eventId) {
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            Survey survey = require(eventId);
            survey.close(now());
            surveys.save(survey);
            audit.append(operator, "CLOSE_SURVEY", eventId, surveys.countResponses(eventId) + " 份回覆");
        });
    }

    private record Notice(Event event, List<Student> recipients) {
    }

    /** 設定填完問卷才能取得參與證明；有人填寫後也能改，已經發出的證明不受影響。 */
    public void requireForCertificate(User operator, String eventId, boolean required) {
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            Survey survey = require(eventId);
            survey.setRequiredForCertificate(required);
            surveys.save(survey);
            audit.append(operator, "SET_SURVEY_CERTIFICATE", eventId, required ? "需填寫" : "不需填寫");
        });
    }

    /** 刪除問卷，已收到的回覆一併刪除。 */
    public void remove(User operator, String eventId) {
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            require(eventId);
            int responses = surveys.countResponses(eventId);
            surveys.delete(eventId);
            audit.append(operator, "DELETE_SURVEY", eventId, responses + " 份回覆");
        });
    }

    /** 匯出報名名單加上每個人的回答，寫入稽核紀錄。 */
    public void export(User operator, String eventId, OutputStream out) {
        Export data = tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.VIEW_GUESTS, event.getUnit());
            return new Export(event.activeRegistrations(), require(eventId), surveys.findResponses(eventId));
        });
        new FeedbackExporter(data.survey(), data.responses()).write(data.guests(), out);
        tx.inTransaction(() -> audit.append(operator, "EXPORT_FEEDBACK", eventId, data.responses().size() + " 份回覆"));
    }

    private record Export(List<Registration> guests, Survey survey, List<SurveyResponse> responses) {
    }

    /** 填寫頁的資料；{@code state} 是這位使用者現在的狀態。 */
    public record Form(Event event, Survey survey, FeedbackState state) {
    }

    /** 統計報表的資料；{@code survey} 為 null 表示還沒有問卷。 */
    public record Report(Event event, Survey survey, List<SurveyResponse> responses) {
    }

    private Survey require(String eventId) {
        return surveys.findById(eventId).orElseThrow(() -> new NotFoundException("這場活動沒有回饋問卷"));
    }

    private Event lock(String eventId) {
        return events.findForUpdate(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
