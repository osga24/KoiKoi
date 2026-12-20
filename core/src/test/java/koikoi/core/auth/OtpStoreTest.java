package koikoi.core.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import koikoi.core.exception.InvalidOtpException;
import koikoi.core.exception.OtpRateLimitException;
import koikoi.core.support.Fixtures;
import koikoi.core.support.MutableClock;

class OtpStoreTest {
    static final String EMAIL = "b11234567@yuntech.edu.tw";

    final MutableClock clock = new MutableClock(Fixtures.T0);
    final OtpStore otp = new OtpStore(clock);

    /** 一定和 {@code code} 不同的 6 碼（字元集沒有 0）。 */
    static String wrong(String code) {
        return "000000";
    }

    @Test
    void issuesSixAlphanumerics() {
        assertTrue(otp.issue(EMAIL).matches("[2-9A-HJKMNP-Z]{6}"));
    }

    @Test
    void caseInsensitive() {
        String code = otp.issue(EMAIL);
        assertDoesNotThrow(() -> otp.verify(EMAIL, code.toLowerCase()));
    }

    @Test
    void wrongCodeRejectedButRightCodeStillWorks() {
        String code = otp.issue(EMAIL);
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, wrong(code)));
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, null));
        assertDoesNotThrow(() -> otp.verify(EMAIL, " " + code + " "));
    }

    @Test
    void codeIsBoundToEmail() {
        String code = otp.issue(EMAIL);
        assertThrows(InvalidOtpException.class, () -> otp.verify("b11234568@yuntech.edu.tw", code));
    }

    @Test
    void expiresAfterFiveMinutes() {
        String code = otp.issue(EMAIL);
        clock.advance(Duration.ofMinutes(5));
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, code));
    }

    @Test
    void validJustBeforeExpiry() {
        String code = otp.issue(EMAIL);
        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        assertDoesNotThrow(() -> otp.verify(EMAIL, code));
    }

    @Test
    void fiveWrongAttemptsInvalidateCode() {
        String code = otp.issue(EMAIL);
        for (int i = 0; i < 5; i++) {
            assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, wrong(code)));
        }
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, code));
    }

    @Test
    void fourWrongAttemptsStillAllowed() {
        String code = otp.issue(EMAIL);
        for (int i = 0; i < 4; i++) {
            assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, wrong(code)));
        }
        assertDoesNotThrow(() -> otp.verify(EMAIL, code));
    }

    @Test
    void resendCooldownSixtySeconds() {
        otp.issue(EMAIL);
        clock.advance(Duration.ofSeconds(59));
        assertThrows(OtpRateLimitException.class, () -> otp.issue(EMAIL));
        clock.advance(Duration.ofSeconds(1));
        assertDoesNotThrow(() -> otp.issue(EMAIL));
    }

    @Test
    void atMostFiveSendsPerHour() {
        for (int i = 0; i < 5; i++) {
            otp.issue(EMAIL);
            clock.advance(Duration.ofMinutes(1));
        }
        assertThrows(OtpRateLimitException.class, () -> otp.issue(EMAIL));

        clock.advance(Duration.ofMinutes(55));
        assertDoesNotThrow(() -> otp.issue(EMAIL));
    }

    @Test
    void reissueInvalidatesOldCode() {
        String old = otp.issue(EMAIL);
        clock.advance(Duration.ofSeconds(60));
        String fresh = otp.issue(EMAIL);
        assumeFalse(old.equals(fresh));

        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, old));
        assertDoesNotThrow(() -> otp.verify(EMAIL, fresh));
    }

    @Test
    void singleUse() {
        String code = otp.issue(EMAIL);
        otp.verify(EMAIL, code);
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, code));
    }

    @Test
    void unknownEmail() {
        assertThrows(InvalidOtpException.class, () -> otp.verify(EMAIL, "123456"));
    }
}
