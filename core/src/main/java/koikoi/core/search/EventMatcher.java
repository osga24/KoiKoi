package koikoi.core.search;

import java.util.List;

import koikoi.core.event.Event;
import koikoi.core.exception.DeliveryException;

/** 從候選活動挑出符合主題的。怎麼判斷由實作決定，{@code core} 不知道背後是哪一種 AI。 */
public interface EventMatcher {
    /** 沒有設定 AI 時為 false。 */
    boolean available();

    /**
     * @return 符合的活動編號；都不符合時為空
     * @throws DeliveryException AI 逾時或無法使用
     */
    List<String> match(String topic, List<Event> candidates);
}
