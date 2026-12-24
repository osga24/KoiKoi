package koikoi.core.survey;

import java.util.List;

/** 問卷的一題；{@code options} 只有單選、多選有，其他題型為空。 */
public record Question(QuestionType type, String title, boolean required, List<String> options) {
}
