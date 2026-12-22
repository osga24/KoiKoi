package koikoi.core.search;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.temporal.TemporalAdjusters;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import koikoi.core.event.Event;

/**
 * 一句找活動的話，拆成程式能判斷的條件（日期、時數）和剩下的主題。
 *
 * @param from       最早的活動日期；null 表示不限
 * @param to         最晚的活動日期；null 表示不限
 * @param creditOnly 只要有認證時數的活動
 * @param topic      去掉時間與時數後的主題；沒有主題時為空字串
 */
public record EventQuery(LocalDate from, LocalDate to, boolean creditOnly, String topic) {
    // shortcut: 只認這些說法，其他時間（寒假、月底）當成主題交給 EventMatcher；常有人用時再加
    private static final Pattern WHEN = Pattern.compile(
            // 日期後面註明的星期（1/8（五））是同一天，一起吃掉
            "(?<![\\d/])(?:(?<year>20\\d\\d)\\s*[/年]\\s*)?(?<mm>1[0-2]|0?[1-9])\\s*[/月]\\s*(?<dd>3[01]|[12]\\d|0?[1-9])(?![\\d/])"
                    + "(?:\\s*[日號])?(?:\\s*[（(]\\s*週?[一二三四五六日天]\\s*[）)]|\\s*週[一二三四五六日天])?"
                    + "|(?<day>今天|今日|今晚|明天|明日|明晚|後天)"
                    + "|(?<weekend>這個?|本|下{1,2}個?)?週(?:末|六日)"
                    + "|(?<weekdayOf>這個?|本|下{1,2}個?)?週(?<weekday>[一二三四五六日天])"
                    + "|(?<week>這個?|本|下{1,2}個?)週"
                    + "|(?<month>這個?|本|下{1,2}個?)月");
    /** 「有沒有時數」是在問有時數的，不算。 */
    private static final Pattern NO_CREDIT = Pattern.compile("(?<!有)(?:不用|不需要|不必|不要|沒有|沒)(?:認證)?時數");
    private static final Pattern CREDIT = Pattern.compile("(?:認證)?時數");
    /** 只用來判斷有沒有剩下主題，不會從主題裡拿掉，否則「有機農業」會變成「機農業」。 */
    private static final Pattern FILLER = Pattern.compile(
            "有沒有|什麼|哪些|哪個|可以|想要|參加|推薦|請問|幫我|活動|舉辦|舉行|[我想要找拿有能的在是嗎呢啊吧]|[\\s\\p{Punct}\\p{IsPunctuation}]");
    private static final String WEEKDAYS = "一二三四五六日";

    /** @param today 換算「明天」「下週」的基準日；一週從週一開始 */
    public static EventQuery parse(String text, LocalDate today) {
        String s = text.strip().replaceAll("星期|禮拜|周(?=[末一二三四五六日天])|(?<=[這本下個])周", "週");
        LocalDate from = null;
        LocalDate to = null;
        Matcher m = WHEN.matcher(s);
        StringBuilder rest = new StringBuilder();
        while (m.find()) {
            LocalDate[] range = range(m, today);
            if (range == null) {
                continue;
            }
            m.appendReplacement(rest, " ");
            // 提到兩個時間（今天或明天）時取整段
            from = from == null || range[0].isBefore(from) ? range[0] : from;
            to = to == null || range[1].isAfter(to) ? range[1] : to;
        }
        s = NO_CREDIT.matcher(m.appendTail(rest)).replaceAll(" ");
        boolean credit = CREDIT.matcher(s).find();
        s = CREDIT.matcher(s).replaceAll(" ").strip().replaceAll("\\s+", " ");
        return new EventQuery(from, to, credit, FILLER.matcher(s).replaceAll("").isEmpty() ? "" : s);
    }

    public boolean hasTopic() {
        return !topic.isEmpty();
    }

    /** 活動符合日期與時數條件；不看主題。 */
    public boolean matches(Event event) {
        LocalDate day = event.getStartTime().toLocalDate();
        return (from == null || !day.isBefore(from))
                && (to == null || !day.isAfter(to))
                && (!creditOnly || event.getCreditHours() != null && event.getCreditHours().signum() > 0);
    }

    /** 不存在的日期（2/30）為 null。 */
    private static LocalDate[] range(Matcher m, LocalDate today) {
        if (m.group("mm") != null) {
            LocalDate date = date(m.group("year"), Integer.parseInt(m.group("mm")), Integer.parseInt(m.group("dd")), today);
            return date == null ? null : day(date);
        }
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (m.group("day") != null) {
            return day(today.plusDays(switch (m.group("day").charAt(0)) {
                case '今' -> 0;
                case '明' -> 1;
                default -> 2;
            }));
        }
        if (m.group("weekday") != null) {
            int index = m.group("weekday").equals("天") ? 6 : WEEKDAYS.indexOf(m.group("weekday"));
            // 只說「週三」是指接下來最近的週三，今天也算
            return day(m.group("weekdayOf") == null
                    ? today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(index + 1)))
                    : monday.plusWeeks(offset(m.group("weekdayOf"))).plusDays(index));
        }
        if (m.group("week") != null) {
            LocalDate start = monday.plusWeeks(offset(m.group("week")));
            return new LocalDate[] {start, start.plusDays(6)};
        }
        if (m.group("month") != null) {
            LocalDate start = today.withDayOfMonth(1).plusMonths(offset(m.group("month")));
            return new LocalDate[] {start, start.with(TemporalAdjusters.lastDayOfMonth())};
        }
        LocalDate saturday = monday.plusWeeks(offset(m.group("weekend"))).plusDays(5);
        return new LocalDate[] {saturday, saturday.plusDays(1)};
    }

    /** 沒寫年份時取接下來最近的一次：今年已經過了就是明年。 */
    private static LocalDate date(String year, int month, int dayOfMonth, LocalDate today) {
        if (dayOfMonth > Month.of(month).maxLength()) {
            return null;
        }
        MonthDay day = MonthDay.of(month, dayOfMonth);
        int y = year != null ? Integer.parseInt(year)
                : day.isBefore(MonthDay.from(today)) ? today.getYear() + 1 : today.getYear();
        return day.isValidYear(y) ? day.atYear(y) : null;
    }

    private static LocalDate[] day(LocalDate date) {
        return new LocalDate[] {date, date};
    }

    private static int offset(String prefix) {
        return prefix == null ? 0 : (int) prefix.chars().filter(c -> c == '下').count();
    }
}
