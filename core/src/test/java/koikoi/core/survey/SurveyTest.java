package koikoi.core.survey;

import static koikoi.core.support.Fixtures.T0;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;

class SurveyTest {
    final Event event = Fixtures.event("E1", Fixtures.unit("D1", "吉他社"), T0.plusDays(1), 10, T0);
    final Registration attended = new Registration(event, Fixtures.student("U1", "B11234567"),
            RegistrationStatus.REGISTERED, T0, null, T0.plusDays(1), CheckInType.QR, Fixtures.staff("U9", "guitar"));
    final Registration absent = new Registration(event, Fixtures.student("U2", "B11234568"),
            RegistrationStatus.REGISTERED, T0, null, null, null, null);
    final Survey survey = Survey.of(event, List.of(
            new Question(QuestionType.RATING, "滿意度", true, null),
            new Question(QuestionType.SINGLE, "從哪裡知道", false, List.of("海報", "朋友")),
            new Question(QuestionType.MULTI, "喜歡的部分", false, List.of("講者", "點心", "場地")),
            new Question(QuestionType.TEXT, "建議", false, List.of("會被清掉"))), "U9", T0);
    final LocalDateTime afterEnd = event.getEndTime().plusHours(1);

    Survey opened() {
        survey.open(event, afterEnd);
        return survey;
    }

    static Question text(String title) {
        return new Question(QuestionType.TEXT, title, false, List.of());
    }

    @Test
    void questionsAreValidated() {
        assertThrows(ValidationException.class, () -> Survey.of(event, List.of(), "U9", T0));
        assertThrows(ValidationException.class,
                () -> Survey.of(event, Collections.nCopies(Survey.MAX_QUESTIONS + 1, text("題目")), "U9", T0));
        assertThrows(ValidationException.class, () -> Survey.of(event, List.of(text("  ")), "U9", T0));
        assertThrows(ValidationException.class, () -> Survey.of(event,
                List.of(new Question(QuestionType.SINGLE, "選一個", false, List.of("只有一個"))), "U9", T0));
        assertThrows(ValidationException.class, () -> Survey.of(event,
                List.of(new Question(QuestionType.MULTI, "選", false, List.of("甲", " 甲 "))), "U9", T0));
        assertThrows(ValidationException.class, () -> Survey.of(event,
                List.of(new Question(null, "沒有題型", false, List.of())), "U9", T0));
    }

    @Test
    void cancelledEventCannotHaveSurvey() {
        Event cancelled = Fixtures.event("E2", event.getUnit(), T0.plusDays(1), 10, T0);
        cancelled.markCancelled(T0);
        assertThrows(ValidationException.class, () -> Survey.of(cancelled, List.of(text("建議")), "U9", T0));
    }

    @Test
    void textAndRatingDropOptions() {
        assertEquals(List.of(), survey.getQuestions().get(3).options());
        assertEquals(List.of(), survey.getQuestions().get(0).options());
    }

    @Test
    void stateFollowsCheckInAndOpening() {
        assertEquals(FeedbackState.NOT_ELIGIBLE, survey.stateFor(event, null, false));
        assertEquals(FeedbackState.NOT_ELIGIBLE, survey.stateFor(event, absent, false));
        assertEquals(FeedbackState.NOT_YET, survey.stateFor(event, attended, false));
        assertThrows(ValidationException.class, () -> survey.close(afterEnd));
        assertThrows(ValidationException.class, () -> survey.open(event, event.getStartTime().minusMinutes(1)));

        survey.open(event, event.getStartTime());
        assertEquals(FeedbackState.OPEN, survey.stateFor(event, attended, false));
        assertEquals(FeedbackState.ANSWERED, survey.stateFor(event, attended, true));
        assertThrows(ValidationException.class, () -> survey.open(event, afterEnd));

        survey.close(afterEnd);
        assertEquals(FeedbackState.CLOSED, survey.stateFor(event, attended, false));

        survey.open(event, afterEnd.plusDays(1));
        assertEquals(FeedbackState.OPEN, survey.stateFor(event, attended, false));
        assertEquals(afterEnd.plusDays(1), survey.getOpenedAt());
    }

    @Test
    void editKeepsOpenState() {
        opened().edit(event, List.of(text("建議")), "U8", afterEnd);

        assertEquals(1, survey.getQuestions().size());
        assertEquals(afterEnd, survey.getOpenedAt());
        assertEquals("U8", survey.getUpdatedBy());
    }

    @Test
    void answersAreCleaned() {
        SurveyResponse r = opened().answer(event, attended, false,
                List.of(List.of(" 4 "), List.of(), List.of("場地", "講者", "場地"), List.of("   ")), afterEnd);

        assertEquals(List.of(List.of("4"), List.of(), List.of("講者", "場地"), List.of()), r.answers());
        assertEquals("U1", r.userId());
    }

    @Test
    void invalidAnswersAreRejected() {
        List<List<String>> valid = List.of(List.of("5"), List.of("海報"), List.of(), List.of("很棒"));
        assertEquals("尚未開放填寫", assertThrows(ValidationException.class,
                () -> survey.answer(event, attended, false, valid, afterEnd)).getMessage());
        opened();
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, with(valid, 0, List.of()), afterEnd));
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, with(valid, 0, List.of("6")), afterEnd));
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, with(valid, 1, List.of("電視")), afterEnd));
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, with(valid, 2, List.of("講者", "電視")), afterEnd));
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, with(valid, 3, List.of("字".repeat(1001))), afterEnd));
        assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, valid.subList(0, 3), afterEnd));
        survey.close(afterEnd);
        ValidationException late = assertThrows(ValidationException.class, () -> survey.answer(event, attended, false, valid, afterEnd));
        assertEquals("已停止填寫", late.getMessage());
    }

    @Test
    void summarizeCountsEachQuestion() {
        List<SurveyResponse> responses = List.of(
                opened().answer(event, attended, false, List.of(List.of("5"), List.of("海報"), List.of("講者", "點心"), List.of("好")), afterEnd),
                new SurveyResponse("E1", "U3", List.of(List.of("4"), List.of(), List.of("講者"), List.of()), afterEnd),
                new SurveyResponse("E1", "U4", List.of(List.of("4"), List.of("朋友"), List.of(), List.of("再辦")), afterEnd));

        List<QuestionResult> results = survey.summarize(responses);

        assertEquals(new QuestionResult(3, List.of(0, 0, 0, 2, 1), 4.33, List.of()), results.get(0));
        assertEquals(new QuestionResult(2, List.of(1, 1), null, List.of()), results.get(1));
        assertEquals(new QuestionResult(2, List.of(2, 1, 0), null, List.of()), results.get(2));
        assertEquals(new QuestionResult(2, List.of(), null, List.of("好", "再辦")), results.get(3));
    }

    private static List<List<String>> with(List<List<String>> answers, int index, List<String> answer) {
        List<List<String>> copy = new ArrayList<>(answers);
        copy.set(index, answer);
        return copy;
    }
}
