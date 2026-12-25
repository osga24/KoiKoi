package koikoi.core.survey;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.ValidationException;

/**
 * 活動的回饋問卷（選用）：主辦者可以事先建好，自己決定何時開放、停止；開放期間報到過的參加者填寫一次。
 * 回覆依題目順序對應，所以有人填寫後題目就不能再改（由 {@code SurveyService} 檢查）。
 */
public class Survey {
    public static final int MAX_QUESTIONS = 20;
    static final int MAX_TITLE = 100;
    static final int MAX_OPTIONS = 10;
    static final int MAX_OPTION = 50;
    static final int MAX_TEXT = 1000;

    private final String eventId;
    private List<Question> questions;
    private LocalDateTime openedAt;
    private LocalDateTime closedAt;
    private boolean requiredForCertificate;
    private String updatedBy;
    private LocalDateTime updatedAt;

    /**
     * 從儲存載入用，不做驗證。
     *
     * @param openedAt 最近一次開放的時間；沒開放過為 null
     * @param closedAt 開放後停止的時間；開放中或沒開放過為 null
     * @param requiredForCertificate 填完問卷才能取得參與證明
     */
    public Survey(String eventId, List<Question> questions, LocalDateTime openedAt, LocalDateTime closedAt,
            boolean requiredForCertificate, String updatedBy, LocalDateTime updatedAt) {
        this.eventId = eventId;
        this.questions = List.copyOf(questions);
        this.openedAt = openedAt;
        this.closedAt = closedAt;
        this.requiredForCertificate = requiredForCertificate;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
    }

    /** 建立問卷，先不開放；題目規則同 {@link #edit}。 */
    public static Survey of(Event event, List<Question> questions, String updatedBy, LocalDateTime now) {
        return new Survey(event.getId(), clean(event, questions), null, null, false, updatedBy, now);
    }

    /** 整份取代題目，開放狀態不變；去掉前後空白，題目不合法時丟出 {@link ValidationException}。 */
    public void edit(Event event, List<Question> questions, String updatedBy, LocalDateTime now) {
        this.questions = clean(event, questions);
        this.updatedBy = updatedBy;
        this.updatedAt = now;
    }

    private static List<Question> clean(Event event, List<Question> questions) {
        if (event.isCancelled()) {
            throw new ValidationException("已取消的活動不能建立問卷");
        }
        if (questions == null || questions.isEmpty() || questions.size() > MAX_QUESTIONS) {
            throw new ValidationException("問卷需有 1 到 " + MAX_QUESTIONS + " 題");
        }
        List<Question> cleaned = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            cleaned.add(clean(questions.get(i), "第 " + (i + 1) + " 題"));
        }
        return List.copyOf(cleaned);
    }

    private static Question clean(Question q, String name) {
        if (q == null || q.type() == null) {
            throw new ValidationException(name + "請選擇題型");
        }
        String title = q.title() == null ? "" : q.title().strip();
        if (title.isEmpty() || length(title) > MAX_TITLE) {
            throw new ValidationException(name + "的題目必填，" + MAX_TITLE + " 字以內");
        }
        if (!q.type().hasOptions()) {
            return new Question(q.type(), title, q.required(), List.of());
        }
        List<String> options = q.options() == null ? List.of()
                : q.options().stream().map(o -> o == null ? "" : o.strip()).toList();
        if (options.size() < 2 || options.size() > MAX_OPTIONS) {
            throw new ValidationException(name + "需有 2 到 " + MAX_OPTIONS + " 個選項");
        }
        if (options.stream().anyMatch(o -> o.isEmpty() || length(o) > MAX_OPTION)) {
            throw new ValidationException(name + "的選項不能空白，" + MAX_OPTION + " 字以內");
        }
        if (new HashSet<>(options).size() != options.size()) {
            throw new ValidationException(name + "有重複的選項");
        }
        return new Question(q.type(), title, q.required(), options);
    }

    /** 開放填寫；停止後可以再開放。活動開始前沒有人報到，開放了也沒人能填。 */
    public void open(Event event, LocalDateTime now) {
        if (event.isCancelled()) {
            throw new ValidationException("已取消的活動不能開放填寫");
        }
        if (now.isBefore(event.getStartTime())) {
            throw new ValidationException("活動開始後才能開放填寫");
        }
        if (isOpen()) {
            throw new ValidationException("問卷已經開放填寫");
        }
        openedAt = now;
        closedAt = null;
    }

    public void close(LocalDateTime now) {
        if (!isOpen()) {
            throw new ValidationException("問卷沒有開放填寫");
        }
        closedAt = now;
    }

    public boolean isOpen() {
        return openedAt != null && closedAt == null;
    }

    /**
     * 一位使用者現在的填寫狀態。
     *
     * @param registration 這位使用者的報名紀錄；沒報名為 null
     * @param answered     已經填過
     */
    public FeedbackState stateFor(Event event, Registration registration, boolean answered) {
        if (registration == null || !registration.isActive() || !registration.isCheckedIn()) {
            return FeedbackState.NOT_ELIGIBLE;
        }
        if (answered) {
            return FeedbackState.ANSWERED;
        }
        if (isOpen() && !event.isCancelled()) {
            return FeedbackState.OPEN;
        }
        return openedAt == null ? FeedbackState.NOT_YET : FeedbackState.CLOSED;
    }

    /**
     * 填寫問卷：狀態要是 {@link FeedbackState#OPEN}，回答逐題檢查。
     * 文字去掉前後空白，空白視為沒作答；多選依選項順序排列並去掉重複。
     *
     * @param answers 依題目順序的回答，沒作答的題目給空清單
     */
    public SurveyResponse answer(Event event, Registration registration, boolean answered,
            List<List<String>> answers, LocalDateTime now) {
        FeedbackState state = stateFor(event, registration, answered);
        if (state != FeedbackState.OPEN) {
            throw new ValidationException(state.getLabel());
        }
        if (answers == null || answers.size() != questions.size()) {
            throw new ValidationException("問卷已更新，請重新整理後再填");
        }
        List<List<String>> cleaned = IntStream.range(0, questions.size())
                .mapToObj(i -> clean(questions.get(i), answers.get(i), "第 " + (i + 1) + " 題"))
                .toList();
        return new SurveyResponse(eventId, registration.getStudent().getId(), cleaned, now);
    }

    private static List<String> clean(Question q, List<String> answer, String name) {
        List<String> given = answer == null ? List.of()
                : answer.stream().filter(Objects::nonNull).map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (given.isEmpty()) {
            if (q.required()) {
                throw new ValidationException(name + "必填");
            }
            return List.of();
        }
        boolean valid = switch (q.type()) {
            case TEXT -> given.size() == 1 && length(given.getFirst()) <= MAX_TEXT;
            case SINGLE -> given.size() == 1 && q.options().contains(given.getFirst());
            case MULTI -> q.options().containsAll(given);
            case RATING -> given.size() == 1 && given.getFirst().matches("[1-5]");
        };
        if (!valid) {
            throw new ValidationException(switch (q.type()) {
                case TEXT -> name + "需在 " + MAX_TEXT + " 字以內";
                case RATING -> name + "請選 1 到 5 分";
                default -> name + "的選項不正確，請重新整理後再填";
            });
        }
        return q.type() == QuestionType.MULTI ? q.options().stream().filter(given::contains).toList() : given;
    }

    /** 每題的統計，順序同題目。 */
    public List<QuestionResult> summarize(List<SurveyResponse> responses) {
        return IntStream.range(0, questions.size())
                .mapToObj(i -> QuestionResult.of(questions.get(i), responses.stream().map(r -> r.answer(i)).toList()))
                .toList();
    }

    private static int length(String s) {
        return s.codePointCount(0, s.length());
    }

    public String getEventId() {
        return eventId;
    }

    public List<Question> getQuestions() {
        return questions;
    }

    public LocalDateTime getOpenedAt() {
        return openedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public boolean isRequiredForCertificate() {
        return requiredForCertificate;
    }

    /** 隨時可以改；只影響之後取得證明，已經發出的證明不受影響。 */
    public void setRequiredForCertificate(boolean requiredForCertificate) {
        this.requiredForCertificate = requiredForCertificate;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
