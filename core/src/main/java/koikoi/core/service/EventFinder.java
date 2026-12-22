package koikoi.core.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import koikoi.core.event.Event;
import koikoi.core.exception.DeliveryException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.search.EventMatcher;
import koikoi.core.search.EventQuery;
import koikoi.core.user.User;

/** 用一句話找活動（BRW-09）：日期與時數由程式判斷，只有主題交給 {@link EventMatcher}。 */
public class EventFinder {
    private static final int MAX_LENGTH = 100;
    // shortcut: 只看最近的 50 場，避免提示太長；同時舉行的公開活動常超過時改成先用關鍵字或向量篩一輪
    private static final int MAX_CANDIDATES = 50;

    private final EventService events;
    private final EventMatcher matcher;
    private final Clock clock;
    private final int perDay;
    // shortcut: 次數只記在記憶體，重開伺服器歸零；要跨重開或多台伺服器時改存資料庫
    private final Map<String, Integer> used = new HashMap<>();
    private LocalDate usedOn;

    /** @param perDay 每人每天最多問 {@code matcher} 幾次 */
    public EventFinder(EventService events, EventMatcher matcher, Clock clock, int perDay) {
        this.events = events;
        this.matcher = matcher;
        this.clock = clock;
        this.perDay = perDay;
    }

    /** 符合的公開活動，依開始時間排序。句子只有日期或時數時不會用到 {@link EventMatcher}，也不算次數。 */
    public List<Event> find(User user, String text) {
        if (user == null) {
            throw new PermissionDeniedException("請先登入");
        }
        if (text == null || text.isBlank()) {
            return List.of();
        }
        if (text.strip().length() > MAX_LENGTH) {
            throw new ValidationException("搜尋文字最多 " + MAX_LENGTH + " 字");
        }
        LocalDate today = LocalDate.now(clock);
        EventQuery query = EventQuery.parse(text, today);
        List<Event> candidates = events.upcoming().stream().filter(query::matches).toList();
        if (!query.hasTopic() || candidates.isEmpty()) {
            return candidates;
        }
        if (!matcher.available()) {
            throw new DeliveryException("AI 功能尚未啟用", null);
        }
        countUse(user, today);
        List<Event> sent = candidates.stream().limit(MAX_CANDIDATES).toList();
        // 從送出去的活動裡挑，AI 編出來的編號自然對不上
        Set<String> ids = new HashSet<>(matcher.match(query.topic(), sent));
        return sent.stream().filter(e -> ids.contains(e.getId())).toList();
    }

    private synchronized void countUse(User user, LocalDate today) {
        if (!today.equals(usedOn)) {
            used.clear();
            usedOn = today;
        }
        if (used.merge(user.getId(), 1, Integer::sum) > perDay) {
            throw new ValidationException("今天的搜尋次數已達上限，明天再試");
        }
    }
}
