package koikoi.core.survey;

import java.util.List;
import java.util.stream.IntStream;

/**
 * 一題的統計。
 *
 * @param answered 有作答的人數
 * @param counts   單選、多選：每個選項被選的次數（順序同選項）；1 到 5 分：各分數的人數；文字題為空
 * @param average  1 到 5 分的平均（小數兩位）；其他題型或沒人作答為 null
 * @param texts    文字題的回答，依填寫先後；其他題型為空
 */
public record QuestionResult(int answered, List<Integer> counts, Double average, List<String> texts) {
    static QuestionResult of(Question question, List<List<String>> answers) {
        List<List<String>> given = answers.stream().filter(a -> !a.isEmpty()).toList();
        return switch (question.type()) {
            case TEXT -> new QuestionResult(given.size(), List.of(), null, given.stream().map(List::getFirst).toList());
            case SINGLE, MULTI -> new QuestionResult(given.size(),
                    question.options().stream().map(o -> count(given, o)).toList(), null, List.of());
            case RATING -> new QuestionResult(given.size(),
                    IntStream.rangeClosed(1, 5).mapToObj(n -> count(given, String.valueOf(n))).toList(),
                    given.isEmpty() ? null
                            : Math.round(given.stream().mapToInt(a -> Integer.parseInt(a.getFirst())).average()
                                    .orElseThrow() * 100) / 100.0,
                    List.of());
        };
    }

    private static int count(List<List<String>> answers, String value) {
        return (int) answers.stream().filter(a -> a.contains(value)).count();
    }
}
