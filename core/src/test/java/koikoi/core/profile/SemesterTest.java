package koikoi.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SemesterTest {
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            // 規格 6.2 的例子
            "2026-10-15, 115-1",
            "2027-01-10, 115-1",
            "2027-03-01, 115-2",
            // 月份邊界
            "2026-07-31, 114-2",
            "2026-08-01, 115-1",
            "2026-12-31, 115-1",
            "2027-01-31, 115-1",
            "2027-02-01, 115-2",
            "2027-07-31, 115-2"})
    void of(LocalDate date, String expected) {
        assertEquals(expected, Semester.of(date).toString());
    }

    @Test
    void ordersByYearThenTerm() {
        assertTrue(new Semester(115, 1).compareTo(new Semester(114, 2)) > 0);
        assertTrue(new Semester(115, 2).compareTo(new Semester(115, 1)) > 0);
    }
}
