package koikoi.core.user;

import static koikoi.core.support.Fixtures.admin;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.user.MenuItem.EXPLORE;
import static koikoi.core.user.MenuItem.MANAGE;
import static koikoi.core.user.MenuItem.MY_EVENTS;
import static koikoi.core.user.MenuItem.PROFILE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;
import koikoi.core.unit.Unit;

class UserTest {
    final Unit club = Fixtures.unit("D1", "吉他社");
    final Unit other = Fixtures.unit("D2", "熱舞社");

    @Test
    void menuForPlainStudent() {
        assertEquals(List.of(EXPLORE, MY_EVENTS, PROFILE), student("U1", "B11234567").getMenu());
    }

    @Test
    void menuForStaffWithoutRoles() {
        assertEquals(List.of(EXPLORE, PROFILE), staff("U2", "office").getMenu());
    }

    @Test
    void menuForStudentOrganizer() {
        assertEquals(List.of(EXPLORE, MY_EVENTS, MANAGE, PROFILE),
                organizerOf(student("U1", "B11234567"), club).getMenu());
    }

    @Test
    void menuForAdminStaff() {
        assertEquals(List.of(EXPLORE, MANAGE, PROFILE), admin(staff("U2", "office")).getMenu());
    }

    @Test
    void organizerLimitedToOwnUnitAndUnitScopedActions() {
        User user = organizerOf(staff("U2", "office"), club);
        assertTrue(user.can(Action.EDIT_EVENT, club));
        assertTrue(user.can(Action.CHECK_IN, club));
        assertTrue(user.can(Action.VIEW_GUESTS, club));
        assertFalse(user.can(Action.CHECK_IN, other));
        assertFalse(user.can(Action.MANAGE_UNITS, null));
        assertFalse(user.isAdmin());
        assertThrows(PermissionDeniedException.class, () -> user.require(Action.EDIT_EVENT, other));
    }

    @Test
    void adminMayDoAnything() {
        User user = admin(staff("U2", "office"));
        assertTrue(user.can(Action.MANAGE_UNITS, null));
        assertTrue(user.can(Action.CHECK_IN, other));
    }

    @Test
    void renameValidatesLength() {
        User user = student("U1", "B11234567");
        assertThrows(ValidationException.class, () -> user.rename("名".repeat(31)));
        user.rename(" " + "名".repeat(30) + " ");
        assertEquals("名".repeat(30), user.getName());
    }

    @Test
    void editProfileValidatesBioAndKeepsOldValuesOnFailure() {
        User user = student("U1", "B11234567");
        user.editProfile("王小明", " 吉他社社長 ", true, " Koi_Fan ");
        assertEquals("吉他社社長", user.getBio());
        assertTrue(user.isPublicProfile());
        assertEquals("koi_fan", user.getHandle());

        assertThrows(ValidationException.class, () -> user.editProfile("王大明", "字".repeat(151), false, null));
        assertThrows(ValidationException.class, () -> user.editProfile(" ", "", false, null));
        assertThrows(ValidationException.class, () -> user.editProfile("王大明", "", false, "1koi"));
        assertEquals("王小明", user.getName());
        assertTrue(user.isPublicProfile());
        assertEquals("koi_fan", user.getHandle());

        user.editProfile("王小明", null, false, " ");
        assertEquals("", user.getBio());
        assertFalse(user.isPublicProfile());
        assertNull(user.getHandle());
    }

    @Test
    void handleIsLowercaseLettersDigitsAndUnderscore() {
        assertEquals("abc", User.normalizeHandle("ABC"));
        assertEquals("a" + "1".repeat(19), User.normalizeHandle("a" + "1".repeat(19)));
        for (String bad : new String[] {"ab", "a".repeat(21), "_koi", "9koi", "koi-fan", "koi.fan", "小明abc"}) {
            assertThrows(ValidationException.class, () -> User.normalizeHandle(bad), bad);
        }
    }
}
