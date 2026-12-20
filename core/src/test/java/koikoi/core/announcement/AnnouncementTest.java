package koikoi.core.announcement;

import static koikoi.core.support.Fixtures.T0;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;
import koikoi.core.unit.Unit;

class AnnouncementTest {
    final Unit unit = Fixtures.unit("D1", "吉他社");
    final LocalDate today = T0.toLocalDate();

    Announcement post(String title, String body, LocalDate showUntil) {
        return Announcement.post("A1", unit, title, body, showUntil, "U0", T0);
    }

    void assertInvalid(String title, String body, LocalDate showUntil) {
        assertThrows(ValidationException.class, () -> post(title, body, showUntil));
    }

    @Test
    void titleRequiredUpTo40Characters() {
        assertEquals("社".repeat(40), post(" " + "社".repeat(40) + " ", null, today).getTitle());
        // 以字數計算：每個表情符號佔兩個 char
        assertDoesNotThrow(() -> post("🎸".repeat(40), "", today));
        assertInvalid("社".repeat(41), "", today);
        assertInvalid(" ", "", today);
        assertInvalid(null, "", today);
    }

    @Test
    void bodyOptionalUpTo300Characters() {
        assertEquals("", post("公告", null, today).getBody());
        assertEquals("內容", post("公告", " 內容 ", today).getBody());
        assertDoesNotThrow(() -> post("公告", "字".repeat(300), today));
        assertInvalid("公告", "字".repeat(301), today);
    }

    @Test
    void showUntilBetweenTodayAndSixtyDaysLater() {
        assertDoesNotThrow(() -> post("公告", "", today));
        assertDoesNotThrow(() -> post("公告", "", today.plusDays(60)));
        assertInvalid("公告", "", today.minusDays(1));
        assertInvalid("公告", "", today.plusDays(61));
        assertInvalid("公告", "", null);
    }

    @Test
    void inactiveUnitCannotPost() {
        unit.setActive(false);
        assertInvalid("公告", "", today);
    }

    @Test
    void shownThroughTheLastDayWhileUnitIsActive() {
        Announcement a = post("公告", "", today.plusDays(1));
        assertTrue(a.isShownOn(today.plusDays(1)));
        assertFalse(a.isShownOn(today.plusDays(2)));
        unit.setActive(false);
        assertFalse(a.isShownOn(today));
    }
}
