package koikoi.core.event;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.details;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import koikoi.core.exception.AlreadyRegisteredException;
import koikoi.core.exception.EventClosedException;
import koikoi.core.exception.EventFullException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.exception.RegistrationException;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class EventTest {
    static final LocalDateTime START = T0.plusDays(1);
    static final LocalDateTime END = START.plusHours(2);

    final Unit unit = unit("D1", "吉他社");
    final Student alice = student("U1", "B11234567");
    final Student bob = student("U2", "B11234568");

    Event event(int capacity) {
        return Fixtures.event("E1", unit, START, capacity, T0);
    }

    @Nested
    class Status {
        @Test
        void openWhenSeatsLeft() {
            assertEquals(EventStatus.OPEN, event(2).statusAt(T0));
        }

        @Test
        void fullWhenRegistrationsReachCapacity() {
            Event e = event(1);
            e.register(alice, T0);
            assertEquals(EventStatus.FULL, e.statusAt(T0));
        }

        @Test
        void ongoingFromStartUntilEnd() {
            Event e = event(1);
            e.register(alice, T0);
            assertEquals(EventStatus.ONGOING, e.statusAt(START));
            assertEquals(EventStatus.ONGOING, e.statusAt(END.minusSeconds(1)));
        }

        @Test
        void endedAtEndTime() {
            assertEquals(EventStatus.ENDED, event(1).statusAt(END));
        }

        @Test
        void cancelledWinsOverEverything() {
            Event e = event(1);
            e.markCancelled(T0);
            assertEquals(EventStatus.CANCELLED, e.statusAt(T0));
            assertEquals(EventStatus.CANCELLED, e.statusAt(END.plusDays(1)));
        }

        @Test
        void listViewUsesStoredCountsWithoutRegistrations() {
            Event e = new Event("E9", unit, details(START, 3), false, "U0", T0, T0, 3, 1);
            assertEquals(EventStatus.FULL, e.statusAt(T0));
            assertEquals(1, e.checkedInCount());
            assertThrows(IllegalStateException.class, () -> e.registrationOf(alice));
        }
    }

    @Nested
    class Register {
        @Test
        void addsActiveRegistration() {
            Event e = event(2);
            Registration r = e.register(alice, T0);
            assertTrue(r.isActive());
            assertEquals(1, e.registeredCount());
            assertEquals(1, e.remainingSeats());
        }

        @Test
        void closedOnceStarted() {
            Event e = event(2);
            assertThrows(EventClosedException.class, () -> e.register(alice, START));
        }

        @Test
        void closedWhenCancelled() {
            Event e = event(2);
            e.markCancelled(T0);
            assertThrows(EventClosedException.class, () -> e.register(alice, T0));
        }

        @Test
        void rejectsSecondRegistration() {
            Event e = event(2);
            e.register(alice, T0);
            assertThrows(AlreadyRegisteredException.class, () -> e.register(alice, T0));
        }

        @Test
        void rejectsWhenFull() {
            Event e = event(1);
            e.register(alice, T0);
            assertThrows(EventFullException.class, () -> e.register(bob, T0));
        }

        @Test
        void reRegisterAfterCancelReusesSameRecord() {
            Event e = event(1);
            Registration first = e.register(alice, T0);
            e.cancel(alice, T0.plusHours(1));
            assertEquals(EventStatus.OPEN, e.statusAt(T0.plusHours(1)));

            Registration second = e.register(alice, T0.plusHours(2));

            assertSame(first, second);
            assertTrue(second.isActive());
            assertEquals(T0.plusHours(2), second.getRegisteredAt());
            assertNull(second.getCancelledAt());
            assertEquals(1, e.activeRegistrations().size());
        }
    }

    @Nested
    class Cancel {
        @Test
        void freesTheSeat() {
            Event e = event(1);
            e.register(alice, T0);
            e.cancel(alice, T0);
            assertEquals(RegistrationStatus.CANCELLED, e.registrationOf(alice).orElseThrow().getStatus());
            assertDoesNotThrow(() -> e.register(bob, T0));
        }

        @Test
        void notAllowedAfterCheckIn() {
            Event e = event(2);
            Registration r = e.register(alice, T0);
            LocalDateTime beforeStart = START.minusMinutes(30);
            r.checkIn(Fixtures.staff("U9", "club"), CheckInType.MANUAL, beforeStart);
            var ex = assertThrows(RegistrationException.class, () -> e.cancel(alice, beforeStart));
            assertEquals("已報到，不能取消報名", ex.getMessage());
        }

        @Test
        void notAllowedAfterStart() {
            Event e = event(2);
            e.register(alice, T0);
            assertThrows(EventClosedException.class, () -> e.cancel(alice, START));
        }

        @Test
        void requiresActiveRegistration() {
            assertThrows(NotRegisteredException.class, () -> event(2).cancel(alice, T0));
        }
    }

    @Nested
    class Validation {
        EventDetails withTitle(String title) {
            return details(title, START, END, 10, null);
        }

        EventDetails withHours(String hours) {
            return details("社課", START, END, 10, hours == null ? null : new BigDecimal(hours));
        }

        EventDetails withCover(String color) {
            return new EventDetails("社課", "", "EN101", START, END, 10, null, null, null, color, CoverLayout.CENTER,
                    null, null);
        }

        void assertInvalid(EventDetails d) {
            assertThrows(ValidationException.class, () -> Event.create("E1", unit, d, "U0", T0));
        }

        @Test
        void titleUpTo50Characters() {
            assertDoesNotThrow(() -> Event.create("E1", unit, withTitle("社".repeat(50)), "U0", T0));
            assertInvalid(withTitle("社".repeat(51)));
            assertInvalid(withTitle("  "));
        }

        @Test
        void locationRequired() {
            assertInvalid(new EventDetails("社課", "", " ", START, END, 10, null, null, null, null, null, null, null));
        }

        @Test
        void startMustBeAfterNow() {
            assertInvalid(details("社課", T0, T0.plusHours(1), 10, null));
            assertInvalid(details("社課", T0.minusMinutes(1), T0.plusHours(1), 10, null));
        }

        @Test
        void endMustBeAfterStart() {
            assertInvalid(details("社課", START, START, 10, null));
            assertInvalid(details("社課", START, START.minusMinutes(1), 10, null));
        }

        @Test
        void capacityAtLeastOne() {
            assertInvalid(details("社課", START, END, 0, null));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0.5", "1", "1.50", "24"})
        void creditHoursInHalfHourStepsUpTo24(String hours) {
            assertDoesNotThrow(() -> Event.create("E1", unit, withHours(hours), "U0", T0));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-1", "0.25", "1.3", "24.5"})
        void creditHoursRejected(String hours) {
            assertInvalid(withHours(hours));
        }

        @Test
        void creditHoursOptional() {
            assertNull(Event.create("E1", unit, withHours(null), "U0", T0).getCreditHours());
        }

        @Test
        void imagesKeptThroughCreateAndEdit() {
            Event e = Event.create("E1", unit,
                    new EventDetails("社課", "", "EN101", START, END, 10, null, "IMG1", "BAN1", null, null, null, null), "U0", T0);
            assertEquals("IMG1", e.getImageId());
            assertEquals("IMG1", e.getDetails().imageId());
            assertEquals("BAN1", e.getBannerId());
            assertEquals("BAN1", e.getDetails().bannerId());

            e.edit(new EventDetails("社課", "", "EN101", START, END, 10, null, "IMG2", "BAN2", null, null, null, null), T0);
            assertEquals("IMG2", e.getImageId());
            assertEquals("BAN2", e.getBannerId());
            e.edit(details(START, 10), T0);
            assertNull(e.getImageId());
            assertNull(e.getBannerId());
        }

        @Test
        void coverDefaultsToSplitAndUnitColor() {
            Event e = Event.create("E1", unit, withTitle("社課"), "U0", T0);
            assertEquals(CoverLayout.SPLIT, e.getCoverLayout());
            assertNull(e.getCoverColor());
        }

        @Test
        void coverColorMustBeHex() {
            assertInvalid(withCover("red"));
            assertInvalid(withCover("#12345"));
            Event e = Event.create("E1", unit, withCover("#AA3366"), "U0", T0);
            assertEquals("#aa3366", e.getCoverColor());
            assertEquals(CoverLayout.CENTER, e.getCoverLayout());
            e.edit(withCover(" "), T0);
            assertNull(e.getCoverColor());
        }

        @Test
        void cannotCreateForInactiveUnit() {
            unit.setActive(false);
            assertInvalid(withTitle("社課"));
        }

        @Test
        void editCannotShrinkCapacityBelowRegistrations() {
            Event e = event(3);
            e.register(alice, T0);
            e.register(bob, T0);
            assertThrows(ValidationException.class, () -> e.edit(details(START, 1), T0));
            assertDoesNotThrow(() -> e.edit(details(START, 2), T0));
        }

        @Test
        void editStartMustStillBeAfterNow() {
            Event e = event(3);
            LocalDateTime later = START.minusMinutes(10);
            assertThrows(ValidationException.class, () -> e.edit(details(later.minusMinutes(1), 3), later));
        }

        @Test
        void editAndCancelOnlyBeforeStart() {
            Event e = event(3);
            assertThrows(ValidationException.class, () -> e.edit(details(END.plusDays(1), 3), START));
            assertThrows(ValidationException.class, () -> e.markCancelled(START));
            assertFalse(e.isCancelled());
        }
    }

    @Nested
    class Invite {
        EventDetails withCode(String code) {
            return new EventDetails("社課", "", "EN101", START, END, 10, null, null, null, null, null, code, null);
        }

        Event privateEvent() {
            return Event.create("E1", unit, withCode("CPR2026"), "U0", T0);
        }

        @Test
        void codeIsFourToTwentyCharacters() {
            assertDoesNotThrow(() -> Event.create("E1", unit, withCode("社".repeat(4)), "U0", T0));
            assertDoesNotThrow(() -> Event.create("E1", unit, withCode("a".repeat(20)), "U0", T0));
            assertThrows(ValidationException.class, () -> Event.create("E1", unit, withCode(" abc "), "U0", T0));
            assertThrows(ValidationException.class, () -> Event.create("E1", unit, withCode("a".repeat(21)), "U0", T0));
        }

        @Test
        void blankCodeMeansPublic() {
            Event e = Event.create("E1", unit, withCode("  "), "U0", T0);
            assertFalse(e.isInviteOnly());
            assertNull(e.getInviteCode());
            assertDoesNotThrow(() -> e.requireInvite("隨便"));
        }

        @Test
        void codeIsStoredStripped() {
            Event e = Event.create("E1", unit, withCode(" CPR2026 "), "U0", T0);
            assertTrue(e.isInviteOnly());
            assertEquals("CPR2026", e.getInviteCode());
        }

        @Test
        void privateEventNeedsTheCode() {
            Event e = privateEvent();
            assertEquals("請輸入邀請碼", assertThrows(RegistrationException.class, () -> e.requireInvite(null)).getMessage());
            assertEquals("請輸入邀請碼", assertThrows(RegistrationException.class, () -> e.requireInvite(" ")).getMessage());
            assertEquals("邀請碼不正確",
                    assertThrows(RegistrationException.class, () -> e.requireInvite("CPR2025")).getMessage());
            assertDoesNotThrow(() -> e.requireInvite(" cpr2026 "));
        }
    }

    @Nested
    class CheckInWindow {
        @Test
        void scanOpensSixtyMinutesBeforeStartAndClosesAtEnd() {
            Event e = event(3);
            assertFalse(e.isCheckInOpen(START.minusMinutes(61)));
            assertTrue(e.isCheckInOpen(START.minusMinutes(60)));
            assertTrue(e.isCheckInOpen(END.minusSeconds(1)));
            assertFalse(e.isCheckInOpen(END));
        }

        @Test
        void manualStaysOpenSevenDaysAfterEnd() {
            Event e = event(3);
            assertFalse(e.isManualCheckInOpen(START.minusMinutes(61)));
            assertTrue(e.isManualCheckInOpen(START.minusMinutes(60)));
            assertTrue(e.isManualCheckInOpen(END.plusDays(7).minusSeconds(1)));
            assertFalse(e.isManualCheckInOpen(END.plusDays(7)));
        }

        @Test
        void closedWhenCancelled() {
            Event e = event(3);
            e.markCancelled(T0);
            assertFalse(e.isCheckInOpen(START));
            assertFalse(e.isManualCheckInOpen(START));
        }
    }

    @Test
    void staffIdentityCannotRegister() {
        Staff staff = Fixtures.staff("U5", "club");
        assertFalse(staff.canRegister());
        assertTrue(alice.canRegister());
    }
}
