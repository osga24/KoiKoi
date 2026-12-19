package koikoi.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class IdentityResolverTest {
    final IdentityResolver resolver = new IdentityResolver("YunTech.edu.tw");

    @Test
    void studentIdUppercasedAndEmailLowercased() {
        assertEquals(Optional.of(new Identity("b11234567@yuntech.edu.tw", "B11234567")),
                resolver.resolve("  B11234567@YUNTECH.edu.tw "));
        assertEquals(Optional.of(new Identity("m11234567@yuntech.edu.tw", "M11234567")),
                resolver.resolve("m11234567@yuntech.edu.tw"));
    }

    @Test
    void otherSchoolAddressIsStaff() {
        Identity staff = resolver.resolve("Activity.Office@yuntech.edu.tw").orElseThrow();
        assertEquals(new Identity("activity.office@yuntech.edu.tw", null), staff);
        assertFalse(staff.isStudent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"b1123456", "b112345678", "bb1123456", "11234567b", "b1123456x"})
    void almostStudentIdIsStaff(String local) {
        assertEquals(Optional.of(new Identity(local + "@yuntech.edu.tw", null)),
                resolver.resolve(local + "@yuntech.edu.tw"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "b11234567@mail.yuntech.edu.tw",
            "b11234567@gmail.com",
            "b11234567@evilyuntech.edu.tw",
            "b11234567@yuntech.edu.tw.evil.com",
            "b11234567",
            "@yuntech.edu.tw",
            "a@b@yuntech.edu.tw",
            "b 11234567@yuntech.edu.tw",
            "王小明@yuntech.edu.tw"})
    void rejectsOutsideSchoolDomainOrMalformed(String email) {
        assertTrue(resolver.resolve(email).isEmpty());
    }
}
