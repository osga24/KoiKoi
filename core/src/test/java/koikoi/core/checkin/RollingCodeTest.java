package koikoi.core.checkin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import koikoi.core.exception.InvalidTicketException;
import koikoi.core.support.Fixtures;

class RollingCodeTest {
    static final Instant NOW = Instant.parse("2026-12-20T02:00:07Z");

    final RollingCode rolling = new RollingCode("0123456789abcdef0123456789abcdef".getBytes());
    final Ticket ticket = Ticket.issue(Fixtures.student("U1", "B11234567"));
    final long current = RollingCode.stepAt(NOW);

    String macOf(long step) {
        return RollingCode.parse(rolling.codeFor(ticket, step)).mac();
    }

    @Test
    void codeHasDocumentedFormat() {
        RollingCode.Payload p = RollingCode.parse(rolling.codeFor(ticket, current));
        assertEquals(ticket.getTicketId(), p.ticketId());
        assertEquals(current, p.step());
        assertTrue(rolling.codeFor(ticket, current).startsWith("KOI1." + ticket.getTicketId() + "." + current + "."));
    }

    @Test
    void acceptsCurrentAndPreviousStep() {
        assertTrue(rolling.verify(ticket, current, macOf(current), NOW));
        assertTrue(rolling.verify(ticket, current - 1, macOf(current - 1), NOW));
    }

    @Test
    void rejectsOlderAndFutureSteps() {
        assertFalse(rolling.verify(ticket, current - 2, macOf(current - 2), NOW));
        assertFalse(rolling.verify(ticket, current + 1, macOf(current + 1), NOW));
    }

    @Test
    void rejectsTamperedMac() {
        String mac = macOf(current);
        String tampered = (mac.charAt(0) == 'A' ? "B" : "A") + mac.substring(1);
        assertFalse(rolling.verify(ticket, current, tampered, NOW));
        assertFalse(rolling.verify(ticket, current, mac.substring(1), NOW));
    }

    @Test
    void rejectsMacFromAnotherKey() {
        RollingCode other = new RollingCode("another-secret-key-another-secret".getBytes());
        String foreign = RollingCode.parse(other.codeFor(ticket, current)).mac();
        assertFalse(rolling.verify(ticket, current, foreign, NOW));
    }

    @Test
    void rejectsMacOfAnotherStep() {
        assertFalse(rolling.verify(ticket, current, macOf(current - 1), NOW));
    }

    @Test
    void stepsAreFifteenSeconds() {
        assertEquals(current, RollingCode.stepAt(NOW.plusSeconds(7)));
        assertNotEquals(current, RollingCode.stepAt(NOW.plusSeconds(8)));
        assertEquals(8, RollingCode.secondsUntilNextStep(NOW));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"hello", "KOI1.abc.12", "KOI1.abc.12.mac.extra", "KOI2.abc.12.mac",
            "KOI1.abc.twelve.mac", "KOI1.abc.99999999999999999999.mac", "KOI1.abc.12."})
    void parseRejectsMalformed(String code) {
        assertThrows(InvalidTicketException.class, () -> RollingCode.parse(code));
    }
}
