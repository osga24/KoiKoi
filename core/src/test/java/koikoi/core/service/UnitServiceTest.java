package koikoi.core.service;

import static koikoi.core.support.Fixtures.DOMAIN;
import static koikoi.core.support.Fixtures.T0;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import koikoi.core.auth.IdentityResolver;
import koikoi.core.exception.CsvImportException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.support.Fixtures;
import koikoi.core.support.InMemoryMemberRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;
import koikoi.core.unit.UnitType;
import koikoi.core.user.Staff;

class UnitServiceTest {
    static final String VALID = """
            單位名稱,單位類型,主辦者信箱
            資工系學會,學生自治組織,B11234567@yuntech.edu.tw
            吉他社,社團,b11234568@yuntech.edu.tw
            吉他社,CLUB,Activity@YunTech.edu.tw
            """;

    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryMemberRepository members = new InMemoryMemberRepository(units);
    final RecordingAuditLog audit = new RecordingAuditLog();
    final UnitService service = new UnitService(units, members, new InlineTransactionRunner(),
            new IdentityResolver(DOMAIN), audit, new MutableClock(T0));
    final Staff admin = Fixtures.admin(Fixtures.staff("U0", "admin"));

    int importBytes(byte[] bytes) {
        return service.importMembers(admin, new ByteArrayInputStream(bytes));
    }

    int importText(String csv) {
        return importBytes(csv.getBytes(StandardCharsets.UTF_8));
    }

    void assertImportedValidFile() {
        assertEquals(List.of("吉他社", "資工系學會"), units.findAll().stream().map(Unit::getName).toList());
        Unit guitar = units.findByName("吉他社").orElseThrow();
        assertEquals(UnitType.CLUB, guitar.getType());
        assertEquals(UnitType.STUDENT_ASSOCIATION, units.findByName("資工系學會").orElseThrow().getType());
        assertEquals(List.of("b11234568@" + DOMAIN, "activity@" + DOMAIN),
                members.membersOf(guitar.getId()).stream().map(UnitMember::email).toList());
    }

    @Test
    void validFileCreatesUnitsAndMembers() {
        assertEquals(3, importText(VALID));
        assertImportedValidFile();
        assertEquals("IMPORT_MEMBERS", audit.entries.getLast().action());
    }

    @Test
    void reimportAddsNothing() {
        importText(VALID);
        assertEquals(0, importText(VALID));
        assertEquals(2, units.findAll().size());
        assertEquals(3, members.members.size());
    }

    @Test
    void existingUnitIsReused() {
        Unit existing = new Unit("D9", "吉他社", UnitType.CLUB, "老社團", "#123456", true, T0);
        units.save(existing);
        importText(VALID);
        assertEquals(2, members.membersOf("D9").size());
        assertEquals("老社團", units.findById("D9").orElseThrow().getDescription());
    }

    @Test
    void errorsListRowNumbersAndWriteNothing() {
        String csv = """
                單位名稱,單位類型,主辦者信箱
                資工系學會,學生自治組織,b11234567@yuntech.edu.tw
                吉他社,樂團,b11234568@yuntech.edu.tw
                熱舞社,社團,b11234569@yuntech.edu.tw
                熱舞社,社團,someone@gmail.com
                """;

        var ex = assertThrows(CsvImportException.class, () -> importText(csv));

        assertEquals(2, ex.getErrors().size());
        assertTrue(ex.getErrors().get(0).startsWith("第 3 列「單位類型」"), ex.getErrors().get(0));
        assertTrue(ex.getErrors().get(1).startsWith("第 5 列「主辦者信箱」"), ex.getErrors().get(1));
        assertTrue(units.findAll().isEmpty());
        assertTrue(members.members.isEmpty());
        assertTrue(audit.entries.isEmpty());
    }

    @Test
    void readsBig5File() {
        assertEquals(3, importBytes(VALID.getBytes(Charset.forName("MS950"))));
        assertImportedValidFile();
    }

    @Test
    void readsUtf8WithBomAndCrLf() {
        byte[] body = VALID.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);

        assertEquals(3, importBytes(withBom));
        assertImportedValidFile();
    }

    @Test
    void columnOrderDoesNotMatter() {
        assertEquals(1, importText("主辦者信箱,單位名稱,單位類型\nb11234567@yuntech.edu.tw,吉他社,社團\n"));
    }

    @Test
    void missingHeaderColumnReported() {
        var ex = assertThrows(CsvImportException.class,
                () -> importText("單位名稱,主辦者信箱\n吉他社,b11234567@yuntech.edu.tw\n"));
        assertEquals(List.of("第 1 列缺少欄位：單位類型"), ex.getErrors());
    }

    @Test
    void emptyFileReported() {
        assertThrows(CsvImportException.class, () -> importText(""));
    }

    @Test
    void trailingEmptyColumnFromExcelAccepted() {
        assertEquals(1, importText("單位名稱,單位類型,主辦者信箱,\n吉他社,社團,b11234567@yuntech.edu.tw,\n"));
    }

    @Test
    void removeMemberWithSameEmailUsedToAdd() {
        units.save(Fixtures.unit("D1", "吉他社"));
        service.addMember(admin, "D1", "B11234567@YunTech.edu.tw");

        service.removeMember(admin, "D1", "B11234567@YunTech.edu.tw");

        assertTrue(members.membersOf("D1").isEmpty());
    }

    @Test
    void publicListHidesInactiveUnitsAdminListNeedsAdmin() {
        units.save(Fixtures.unit("D1", "吉他社"));
        units.save(Fixtures.unit("D2", "熱舞社"));
        service.setActive(admin, "D2", false);

        assertEquals(List.of("吉他社"), service.active().stream().map(Unit::getName).toList());
        assertEquals(2, service.all(admin).size());
        Staff organizer = Fixtures.organizerOf(Fixtures.staff("U1", "guitar"), units.findById("D1").orElseThrow());
        assertThrows(PermissionDeniedException.class, () -> service.all(organizer));
    }

    @Test
    void onlyAdminCanImport() {
        Staff organizer = Fixtures.organizerOf(Fixtures.staff("U1", "guitar"), Fixtures.unit("D1", "吉他社"));
        assertThrows(PermissionDeniedException.class,
                () -> service.importMembers(organizer, new ByteArrayInputStream(VALID.getBytes(StandardCharsets.UTF_8))));
        assertTrue(units.findAll().isEmpty());
    }
}
