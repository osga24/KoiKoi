package koikoi.core.profile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

import koikoi.core.event.ParticipationState;
import koikoi.core.event.Registration;

/**
 * 個人參與紀錄：已報到的活動依學期分組（新到舊），加上即將參加與缺席。
 *
 * @param semesters         已報到的活動，依學期分組
 * @param thisSemesterCount 本學期已報到場次
 * @param upcoming          即將參加，依開始時間排序
 * @param absent            缺席（只有本人看得到），新到舊
 */
public record ParticipationSummary(
        List<SemesterGroup> semesters,
        int thisSemesterCount,
        List<Registration> upcoming,
        List<Registration> absent) {

    /** @param registrations 一位學生的所有報名紀錄 */
    public static ParticipationSummary of(List<Registration> registrations, LocalDateTime now) {
        Comparator<Registration> byStart = Comparator.comparing(r -> r.getEvent().getStartTime());
        Map<ParticipationState, List<Registration>> byState = registrations.stream()
                .sorted(byStart)
                .collect(Collectors.groupingBy(r -> r.stateAt(now)));

        Map<Semester, List<Registration>> attended = byState.getOrDefault(ParticipationState.ATTENDED, List.of())
                .stream()
                .collect(Collectors.groupingBy(Registration::semester,
                        () -> new TreeMap<>(Comparator.reverseOrder()), Collectors.toList()));
        List<SemesterGroup> groups = attended.entrySet().stream()
                .map(e -> new SemesterGroup(e.getKey(), e.getValue()))
                .toList();

        int thisSemester = attended.getOrDefault(Semester.of(now.toLocalDate()), List.of()).size();
        return new ParticipationSummary(groups, thisSemester,
                byState.getOrDefault(ParticipationState.UPCOMING, List.of()),
                byState.getOrDefault(ParticipationState.ABSENT, List.of()).reversed());
    }

    /** 所有已報到的紀錄，新到舊。 */
    public List<Registration> attended() {
        return semesters.stream().flatMap(g -> g.registrations().reversed().stream()).toList();
    }

    public int totalCount() {
        return semesters.stream().mapToInt(SemesterGroup::count).sum();
    }

    public BigDecimal totalHours() {
        return semesters.stream().map(SemesterGroup::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 一個學期的參與紀錄，依開始時間排序。 */
    public record SemesterGroup(Semester semester, List<Registration> registrations) {
        public int count() {
            return registrations.size();
        }

        /** 認證時數合計；沒設定時數的活動只計場次。 */
        public BigDecimal hours() {
            return registrations.stream()
                    .map(r -> r.getEvent().getCreditHours())
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }
}
