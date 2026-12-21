package koikoi.core.repository;

import java.util.List;

import koikoi.core.survey.Survey;
import koikoi.core.survey.SurveyResponse;

/** 回饋問卷以活動 ID 為鍵；刪除問卷時回覆一併刪除。 */
public interface SurveyRepository extends Repository<String, Survey> {
    /** 問卷的所有回覆，依填寫時間先後。 */
    List<SurveyResponse> findResponses(String eventId);

    int countResponses(String eventId);

    boolean hasAnswered(String eventId, String userId);

    /** 只在這位使用者還沒填過時新增；回傳 false 表示已經填過。 */
    boolean addResponse(SurveyResponse response);
}
