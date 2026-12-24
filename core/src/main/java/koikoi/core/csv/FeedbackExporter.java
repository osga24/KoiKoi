package koikoi.core.csv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import koikoi.core.event.Registration;
import koikoi.core.survey.Question;
import koikoi.core.survey.Survey;
import koikoi.core.survey.SurveyResponse;

/** 匯出報名名單加上回饋問卷的回答（主辦者用）；沒填寫的人回答欄留空，多選以「、」連接。 */
public class FeedbackExporter extends ParticipantExporter {
    private final List<Question> questions;
    private final Map<String, SurveyResponse> responses;

    public FeedbackExporter(Survey survey, List<SurveyResponse> responses) {
        this.questions = survey.getQuestions();
        this.responses = responses.stream().collect(Collectors.toMap(SurveyResponse::userId, Function.identity()));
    }

    /** 題目前加題號：題目可能重複，也可能和名單的欄位同名。 */
    @Override
    protected String[] header() {
        return Stream.of(Arrays.stream(super.header()), Stream.of("填答時間"),
                IntStream.range(0, questions.size()).mapToObj(i -> (i + 1) + ". " + questions.get(i).title()))
                .flatMap(Function.identity())
                .toArray(String[]::new);
    }

    @Override
    protected List<String> toRow(Registration r) {
        List<String> row = new ArrayList<>(super.toRow(r));
        SurveyResponse response = responses.get(r.getStudent().getId());
        row.add(response == null ? null : format(response.submittedAt()));
        for (int i = 0; i < questions.size(); i++) {
            row.add(response == null ? null : String.join("、", response.answer(i)));
        }
        return row;
    }
}
