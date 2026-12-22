package koikoi.server.ai;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import koikoi.core.event.Event;
import koikoi.core.search.EventMatcher;

/** 請文字模型從公開活動挑出符合主題的（BRW-09）。只送活動資料，不送是誰在找。 */
@Component
public class AiEventMatcher implements EventMatcher {
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final int DESCRIPTION = 80;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d（EEEEE）HH:mm", Locale.TAIWAN);

    private final TextModel model;

    public AiEventMatcher(TextModel model) {
        this.model = model;
    }

    @Override
    public boolean available() {
        return model.enabled();
    }

    @Override
    public List<String> match(String topic, List<Event> candidates) {
        Map<String, Object> schema = Map.of("type", "object",
                "properties", Map.of("ids", Map.of("type", "array", "items",
                        Map.of("type", "string", "enum", candidates.stream().map(Event::getId).toList()))),
                "required", List.of("ids"));
        return model.json(prompt(topic, candidates), schema, TIMEOUT).path("ids").valueStream()
                .map(id -> id.asString("")).toList();
    }

    private static String prompt(String topic, List<Event> candidates) {
        String tag = AiApi.fence();
        return """
                你在幫大學生找校園活動。從活動清單挑出符合學生需求的活動，回傳 JSON：{"ids":["活動編號"]}。
                ・活動的主題要和需求有關才選，例如想學樂器可以選吉他課。
                ・只是勉強沾上邊的不要選；都不符合就回傳空陣列。
                ・需求有提到時段時，活動時間也要符合。

                資料放在 <%s> 與 </%s> 之間。%s
                <%s>
                活動（編號｜名稱｜分類｜單位｜時間｜說明）：
                %s

                學生的需求：%s
                </%s>
                """.formatted(tag, tag, AiApi.DATA_ONLY, tag,
                candidates.stream().map(AiEventMatcher::line).collect(Collectors.joining("\n")), topic, tag);
    }

    private static String line(Event e) {
        return String.join("｜", e.getId(), e.getTitle(), e.getCategory().getLabel(), e.getUnit().getName(),
                WHEN.format(e.getStartTime()), AiApi.clamp(e.getDescription(), DESCRIPTION)).replaceAll("\\s+", " ");
    }
}
