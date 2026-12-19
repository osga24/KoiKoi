package koikoi.core.profile;

import java.time.LocalDate;

/**
 * 學期（民國學年度 + 上/下學期）。8 月至隔年 1 月為上學期，2 月至 7 月為下學期。
 * shortcut: 以月份推算，實際起訖以學校行事曆為準，確認後再調整。
 */
public record Semester(int year, int term) implements Comparable<Semester> {
    public static Semester of(LocalDate date) {
        int month = date.getMonthValue();
        if (month >= 8) {
            return new Semester(date.getYear() - 1911, 1);
        }
        return new Semester(date.getYear() - 1912, month == 1 ? 1 : 2);
    }

    @Override
    public int compareTo(Semester o) {
        return year != o.year ? Integer.compare(year, o.year) : Integer.compare(term, o.term);
    }

    @Override
    public String toString() {
        return year + "-" + term;
    }
}
