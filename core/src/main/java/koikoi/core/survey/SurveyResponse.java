package koikoi.core.survey;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 一位參加者的回覆；{@code answers} 依題目順序，沒作答的題目為空清單。
 * 只由 {@link Survey#answer} 建立（已驗證），或從儲存載入。
 */
public record SurveyResponse(String eventId, String userId, List<List<String>> answers, LocalDateTime submittedAt) {
    /** 第 {@code index} 題的回答。 */
    public List<String> answer(int index) {
        return index < answers.size() ? answers.get(index) : List.of();
    }
}
