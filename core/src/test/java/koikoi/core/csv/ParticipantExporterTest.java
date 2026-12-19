package koikoi.core.csv;

import static koikoi.core.support.Fixtures.T0;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.support.Fixtures;
import koikoi.core.user.Student;

class ParticipantExporterTest {
    final Event event = Fixtures.event("E1", Fixtures.unit("D1", "吉他社"), T0.plusDays(1), 10, T0);

    Registration registration(String name, boolean checkedIn) {
        Student s = new Student("U-" + name, "b11234567@yuntech.edu.tw", "B11234567", name, T0, T0);
        return new Registration(event, s, RegistrationStatus.REGISTERED, T0, null,
                checkedIn ? T0.plusDays(1) : null, checkedIn ? CheckInType.QR : null,
                checkedIn ? Fixtures.staff("U9", "guitar") : null);
    }

    byte[] export(Registration... rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ParticipantExporter().write(List.of(rows), out);
        return out.toByteArray();
    }

    List<String> lines(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8).substring(1).lines().toList();
    }

    @Test
    void startsWithUtf8BomAndHeader() {
        byte[] bytes = export();
        assertArrayEquals(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, Arrays.copyOf(bytes, 3));
        assertEquals(List.of("學號,姓名,Email,報名時間,報到時間,報到方式"), lines(bytes));
    }

    @Test
    void writesRowsWithEmptyCellsForMissingValues() {
        List<String> lines = lines(export(registration("王小明", true), registration("李小華", false)));
        assertEquals("B11234567,王小明,b11234567@yuntech.edu.tw,2026-12-20 10:00,2026-12-21 10:00,掃描", lines.get(1));
        assertEquals("B11234567,李小華,b11234567@yuntech.edu.tw,2026-12-20 10:00,,", lines.get(2));
    }

    @Test
    void formulaCellsArePrefixed() {
        List<String> lines = lines(export(registration("=1+1", false), registration("+886", false),
                registration("-1", false), registration("@SUM(A1)", false), registration("a=b", false)));

        assertEquals("'=1+1", lines.get(1).split(",")[1]);
        assertEquals("'+886", lines.get(2).split(",")[1]);
        assertEquals("'-1", lines.get(3).split(",")[1]);
        assertEquals("'@SUM(A1)", lines.get(4).split(",")[1]);
        assertEquals("a=b", lines.get(5).split(",")[1]);
    }
}
