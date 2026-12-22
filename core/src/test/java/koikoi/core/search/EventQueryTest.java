package koikoi.core.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class EventQueryTest {
    /** 週二。 */
    static final LocalDate TUESDAY = LocalDate.of(2026, 12, 22);

    @Test
    void relativeDays() {
        assertRange("今天", TUESDAY, "2026-12-22", "2026-12-22");
        assertRange("今晚有什麼", TUESDAY, "2026-12-22", "2026-12-22");
        assertRange("明天的講座", TUESDAY, "2026-12-23", "2026-12-23");
        assertRange("後天", TUESDAY, "2026-12-24", "2026-12-24");
        assertRange("今天或明天", TUESDAY, "2026-12-22", "2026-12-23");
    }

    @Test
    void weeksStartOnMondayAndCrossYears() {
        assertRange("這週", TUESDAY, "2026-12-21", "2026-12-27");
        assertRange("下週", TUESDAY, "2026-12-28", "2027-01-03");
        assertRange("下禮拜", TUESDAY, "2026-12-28", "2027-01-03");
        assertRange("下個星期", TUESDAY, "2026-12-28", "2027-01-03");
    }

    @Test
    void weekends() {
        assertRange("週末", TUESDAY, "2026-12-26", "2026-12-27");
        assertRange("這周末", TUESDAY, "2026-12-26", "2026-12-27");
        assertRange("週六日", TUESDAY, "2026-12-26", "2026-12-27");
        assertRange("下週末", TUESDAY, "2027-01-02", "2027-01-03");
        // 今天就是週日時，這週末要包含今天
        assertRange("這週末", LocalDate.of(2026, 12, 27), "2026-12-26", "2026-12-27");
    }

    @Test
    void weekdays() {
        assertRange("週五", TUESDAY, "2026-12-25", "2026-12-25");
        assertRange("星期一", TUESDAY, "2026-12-28", "2026-12-28");
        assertRange("週二", TUESDAY, "2026-12-22", "2026-12-22");
        assertRange("這週日", TUESDAY, "2026-12-27", "2026-12-27");
        assertRange("下禮拜天", TUESDAY, "2027-01-03", "2027-01-03");
    }

    @Test
    void months() {
        assertRange("這個月", TUESDAY, "2026-12-01", "2026-12-31");
        assertRange("下個月", TUESDAY, "2027-01-01", "2027-01-31");
        assertRange("下個月", LocalDate.of(2027, 1, 31), "2027-02-01", "2027-02-28");
    }

    @Test
    void calendarDates() {
        assertRange("12/30", TUESDAY, "2026-12-30", "2026-12-30");
        assertRange("12月30號", TUESDAY, "2026-12-30", "2026-12-30");
        assertRange("12/22", TUESDAY, "2026-12-22", "2026-12-22");
        // 今年已經過了就是明年
        assertRange("1/8 有什麼活動", TUESDAY, "2027-01-08", "2027-01-08");
        assertRange("1 月 8 日", TUESDAY, "2027-01-08", "2027-01-08");
        assertRange("2028/2/29", TUESDAY, "2028-02-29", "2028-02-29");
        assertRange("2027年3月14日", TUESDAY, "2027-03-14", "2027-03-14");
        assertRange("12/30-1/2", TUESDAY, "2026-12-30", "2027-01-02");
    }

    @Test
    void weekdayAfterDateIsNotAnotherDate() {
        assertRange("1/8（五）", TUESDAY, "2027-01-08", "2027-01-08");
        assertRange("1/8(星期五)", TUESDAY, "2027-01-08", "2027-01-08");
        assertRange("1月8日週五", TUESDAY, "2027-01-08", "2027-01-08");
        assertFalse(parse("1/8（五）有什麼活動").hasTopic());
    }

    @Test
    void impossibleDatesStayInTopic() {
        assertNull(parse("2/30").from());
        assertEquals("2/30 講座", parse("2/30 講座").topic());
        assertNull(parse("24/7 自習室").from());
    }

    @Test
    void weekAfterNext() {
        assertRange("下下週三", TUESDAY, "2027-01-06", "2027-01-06");
        assertRange("下下週", TUESDAY, "2027-01-04", "2027-01-10");
    }

    @Test
    void credit() {
        assertTrue(parse("可以拿時數的").creditOnly());
        assertTrue(parse("有沒有認證時數").creditOnly());
        assertFalse(parse("不需要時數的講座").creditOnly());
        assertFalse(parse("講座").creditOnly());
    }

    @Test
    void topicIsWhatRemains() {
        assertFalse(parse("這週末可以拿時數的活動").hasTopic());
        assertFalse(parse("明天有什麼活動？").hasTopic());
        assertEquals("想學樂器", parse("想學樂器").topic());
        assertEquals("有什麼講座", parse("下週有什麼講座").topic());
        // 主題裡的字不能因為去掉虛詞而少掉
        assertEquals("有機農業", parse("有機農業").topic());
        // 認不得的時間留在主題裡
        EventQuery winter = parse("寒假營隊");
        assertNull(winter.from());
        assertEquals("寒假營隊", winter.topic());
        assertNull(parse("週年慶").from());
    }

    private static EventQuery parse(String text) {
        return EventQuery.parse(text, TUESDAY);
    }

    private static void assertRange(String text, LocalDate today, String from, String to) {
        EventQuery q = EventQuery.parse(text, today);
        assertEquals(LocalDate.parse(from), q.from(), text);
        assertEquals(LocalDate.parse(to), q.to(), text);
    }
}
