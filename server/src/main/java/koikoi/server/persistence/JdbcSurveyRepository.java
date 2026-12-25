package koikoi.server.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import koikoi.core.repository.SurveyRepository;
import koikoi.core.survey.Question;
import koikoi.core.survey.Survey;
import koikoi.core.survey.SurveyResponse;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** 題目與回答存成 JSON 字串：只會整份讀寫，不需要在資料庫裡查詢內容。 */
@Repository
public class JdbcSurveyRepository extends JdbcRepository<String, Survey> implements SurveyRepository {
    private static final TypeReference<List<Question>> QUESTIONS = new TypeReference<>() {
    };
    private static final TypeReference<List<List<String>>> ANSWERS = new TypeReference<>() {
    };

    private final JsonMapper json;

    public JdbcSurveyRepository(JdbcClient jdbc, JsonMapper json) {
        super(jdbc);
        this.json = json;
    }

    @Override
    protected String table() {
        return "surveys";
    }

    @Override
    protected String idColumn() {
        return "event_id";
    }

    @Override
    protected Survey mapRow(ResultSet rs) throws SQLException {
        return new Survey(rs.getString("event_id"), json.readValue(rs.getString("questions"), QUESTIONS),
                time(rs, "opened_at"), time(rs, "closed_at"), rs.getBoolean("required_for_certificate"),
                rs.getString("updated_by"), time(rs, "updated_at"));
    }

    @Override
    protected Map<String, Object> toParams(Survey s) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("event_id", s.getEventId());
        p.put("questions", json.writeValueAsString(s.getQuestions()));
        p.put("opened_at", time(s.getOpenedAt()));
        p.put("closed_at", time(s.getClosedAt()));
        p.put("required_for_certificate", s.isRequiredForCertificate());
        p.put("updated_by", s.getUpdatedBy());
        p.put("updated_at", time(s.getUpdatedAt()));
        return p;
    }

    @Override
    public List<SurveyResponse> findResponses(String eventId) {
        return jdbc.sql("SELECT * FROM survey_responses WHERE event_id = :eventId ORDER BY submitted_at, user_id")
                .param("eventId", eventId)
                .query((rs, n) -> new SurveyResponse(rs.getString("event_id"), rs.getString("user_id"),
                        json.readValue(rs.getString("answers"), ANSWERS), time(rs, "submitted_at")))
                .list();
    }

    @Override
    public int countResponses(String eventId) {
        return jdbc.sql("SELECT count(*) FROM survey_responses WHERE event_id = :eventId")
                .param("eventId", eventId).query(Integer.class).single();
    }

    @Override
    public boolean hasAnswered(String eventId, String userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM survey_responses WHERE event_id = :eventId AND user_id = :userId)")
                .param("eventId", eventId).param("userId", userId).query(Boolean.class).single();
    }

    @Override
    public boolean addResponse(SurveyResponse r) {
        return jdbc.sql("INSERT INTO survey_responses (event_id, user_id, answers, submitted_at)"
                + " VALUES (:eventId, :userId, :answers, :submittedAt) ON CONFLICT DO NOTHING")
                .param("eventId", r.eventId())
                .param("userId", r.userId())
                .param("answers", json.writeValueAsString(r.answers()))
                .param("submittedAt", time(r.submittedAt()))
                .update() == 1;
    }
}
