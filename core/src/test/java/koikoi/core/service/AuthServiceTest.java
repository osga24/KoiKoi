package koikoi.core.service;

import static koikoi.core.support.Fixtures.DOMAIN;
import static koikoi.core.support.Fixtures.T0;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.auth.IdentityResolver;
import koikoi.core.auth.OtpStore;
import koikoi.core.exception.EmailNotAllowedException;
import koikoi.core.exception.InvalidOtpException;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.ValidationException;
import koikoi.core.support.Fixtures;
import koikoi.core.support.InMemoryMemberRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InMemoryUserRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingMailSender;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;
import koikoi.core.user.Action;
import koikoi.core.user.AdminRole;
import koikoi.core.user.OrganizerRole;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

class AuthServiceTest {
    static final String STAFF = "activity@" + DOMAIN;

    final MutableClock clock = new MutableClock(T0);
    final InMemoryUserRepository users = new InMemoryUserRepository();
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryMemberRepository members = new InMemoryMemberRepository(units);
    final RecordingMailSender mail = new RecordingMailSender();
    final AuthService auth = new AuthService(users, members, new InlineTransactionRunner(), new OtpStore(clock),
            new IdentityResolver(DOMAIN), mail, clock);

    User login(String email) {
        String normalized = auth.requestCode(email);
        return auth.verifyCode(normalized, mail.lastCode());
    }

    @Test
    void unassignedStaffRejectedWithoutMail() {
        assertThrows(EmailNotAllowedException.class, () -> auth.requestCode(STAFF));
        assertTrue(mail.sent.isEmpty());
    }

    @Test
    void otherDomainRejectedWithoutMail() {
        assertThrows(EmailNotAllowedException.class, () -> auth.requestCode("b11234567@gmail.com"));
        assertTrue(mail.sent.isEmpty());
    }

    @Test
    void studentFirstLoginCreatesStudent() {
        String normalized = auth.requestCode("B11234567@YunTech.edu.tw");
        assertEquals("b11234567@" + DOMAIN, normalized);
        assertEquals(normalized, mail.sent.getLast().to());
        String html = mail.sent.getLast().html();
        assertTrue(html.contains(">" + mail.lastCode() + "</div>") && !html.contains("{{"));

        User user = auth.verifyCode(normalized, mail.lastCode());

        Student student = assertInstanceOf(Student.class, user);
        assertEquals("B11234567", student.getStudentId());
        assertTrue(student.needsWelcome());
        assertTrue(student.getRoles().isEmpty());
        assertEquals(List.of(user), List.copyOf(users.store.values()));
    }

    @Test
    void secondLoginReusesAccount() {
        User first = login("b11234567@" + DOMAIN);
        clock.advance(Duration.ofMinutes(1));
        User second = login("b11234567@" + DOMAIN);
        assertEquals(first.getId(), second.getId());
        assertEquals(1, users.store.size());
    }

    @Test
    void wrongCodeCreatesNoAccount() {
        String normalized = auth.requestCode("b11234567@" + DOMAIN);
        String wrong = mail.lastCode().equals("000000") ? "000001" : "000000";
        assertThrows(InvalidOtpException.class, () -> auth.verifyCode(normalized, wrong));
        assertTrue(users.store.isEmpty());
    }

    @Test
    void organizerGetsOrganizerRole() {
        Unit club = Fixtures.unit("D1", "吉他社");
        units.save(club);
        members.add(new UnitMember("D1", STAFF, "U0", T0));

        User user = login(STAFF);

        assertInstanceOf(Staff.class, user);
        assertEquals(1, user.getRoles().size());
        assertEquals(club, assertInstanceOf(OrganizerRole.class, user.getRoles().getFirst()).getUnit());
        assertTrue(user.can(Action.CHECK_IN, club));
    }

    @Test
    void adminGetsAdminRole() {
        members.admins.add(STAFF);

        User user = login(STAFF);

        assertInstanceOf(AdminRole.class, user.getRoles().getFirst());
        assertTrue(user.isAdmin());
    }

    @Test
    void rolesReloadedOnEveryRequest() {
        units.save(Fixtures.unit("D1", "吉他社"));
        members.add(new UnitMember("D1", STAFF, "U0", T0));
        User user = login(STAFF);

        members.remove("D1", STAFF);

        assertTrue(auth.findUser(user.getId()).orElseThrow().getRoles().isEmpty());
    }

    @Test
    void completeWelcomeRequiresConsent() {
        User user = login("b11234567@" + DOMAIN);

        assertThrows(ValidationException.class, () -> auth.completeWelcome(user, "王小明", false));
        assertTrue(user.needsWelcome());
        assertNull(user.getName());

        auth.completeWelcome(user, " 王小明 ", true);
        assertEquals("王小明", user.getName());
        assertEquals(T0, user.getConsentAt());
    }

    @Test
    void publicProfileOnlyWhenOptedIn() {
        User user = login("b11234567@" + DOMAIN);
        auth.completeWelcome(user, "王小明", true);
        assertThrows(NotFoundException.class, () -> auth.publicProfile(user.getId()));
        assertThrows(NotFoundException.class, () -> auth.publicProfile("U999"));

        auth.updateProfile(user, "王小明", "嗨", true, null);
        auth.changeAvatar(user, "IMG1");

        User shown = auth.publicProfile(user.getId());
        assertEquals("嗨", shown.getBio());
        assertEquals("IMG1", shown.getAvatarId());
    }

    @Test
    void handleIsUniqueAndFindsThePublicProfile() {
        User ming = login("b11234567@" + DOMAIN);
        auth.completeWelcome(ming, "王小明", true);
        User hua = login("b11234568@" + DOMAIN);
        auth.completeWelcome(hua, "林小華", true);

        auth.updateProfile(ming, "王小明", "", true, "Koi_Fan");
        assertEquals(ming, auth.publicProfile("KOI_FAN"));
        // 自己存第二次不算撞名
        auth.updateProfile(ming, "王小明", "嗨", true, "koi_fan");

        ValidationException taken = assertThrows(ValidationException.class,
                () -> auth.updateProfile(hua, "林小華", "", true, "koi_fan"));
        assertEquals("這個 ID 已經有人使用", taken.getMessage());
        assertNull(hua.getHandle());

        auth.updateProfile(ming, "王小明", "", true, "");
        assertThrows(NotFoundException.class, () -> auth.publicProfile("koi_fan"));
    }
}
