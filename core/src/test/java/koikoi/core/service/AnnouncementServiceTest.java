package koikoi.core.service;

import static koikoi.core.support.Fixtures.T0;
import static koikoi.core.support.Fixtures.admin;
import static koikoi.core.support.Fixtures.organizerOf;
import static koikoi.core.support.Fixtures.staff;
import static koikoi.core.support.Fixtures.student;
import static koikoi.core.support.Fixtures.unit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import koikoi.core.announcement.Announcement;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.support.InMemoryAnnouncementRepository;
import koikoi.core.support.InMemoryUnitRepository;
import koikoi.core.support.InlineTransactionRunner;
import koikoi.core.support.MutableClock;
import koikoi.core.support.RecordingAuditLog;
import koikoi.core.unit.Unit;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;

class AnnouncementServiceTest {
    final MutableClock clock = new MutableClock(T0);
    final InMemoryUnitRepository units = new InMemoryUnitRepository();
    final InMemoryAnnouncementRepository announcements = new InMemoryAnnouncementRepository();
    final RecordingAuditLog audit = new RecordingAuditLog();
    final AnnouncementService service = new AnnouncementService(announcements, units, new InlineTransactionRunner(),
            audit, clock);

    final Unit club = unit("D1", "吉他社");
    final Unit dance = unit("D2", "熱舞社");
    final Staff organizer = organizerOf(staff("U9", "guitar"), club);
    final Staff adminUser = admin(staff("U0", "admin"));
    final Student alice = student("U1", "B11234567");
    final LocalDate today = T0.toLocalDate();

    @BeforeEach
    void setUp() {
        units.save(club);
        units.save(dance);
    }

    @Test
    void organizerPostsAndRemovesOnlyForOwnUnit() {
        Announcement mine = service.post(organizer, "D1", "社課暫停", "", today.plusDays(3));
        Announcement theirs = service.post(adminUser, "D2", "熱舞社公告", "", today);

        assertThrows(PermissionDeniedException.class, () -> service.post(organizer, "D2", "公告", "", today));
        assertThrows(PermissionDeniedException.class, () -> service.post(alice, "D1", "公告", "", today));
        assertThrows(PermissionDeniedException.class, () -> service.remove(organizer, theirs.getId()));
        assertThrows(PermissionDeniedException.class, () -> service.remove(alice, mine.getId()));
        service.remove(organizer, mine.getId());

        assertEquals(List.of(theirs.getId()), ids(service.active()));
        assertEquals(List.of("POST_ANNOUNCEMENT", "POST_ANNOUNCEMENT", "DELETE_ANNOUNCEMENT"),
                audit.entries.stream().map(RecordingAuditLog.Entry::action).toList());
        assertThrows(NotFoundException.class, () -> service.remove(adminUser, mine.getId()));
        assertThrows(NotFoundException.class, () -> service.post(adminUser, "D9", "公告", "", today));
    }

    @Test
    void activeHidesExpiredAndInactiveUnitsNewestFirst() {
        Announcement first = service.post(organizer, "D1", "第一則", "", today);
        clock.advance(Duration.ofHours(1));
        Announcement second = service.post(adminUser, "D2", "第二則", "", today.plusDays(1));
        clock.advance(Duration.ofHours(1));
        Announcement third = service.post(organizer, "D1", "第三則", "", today.plusDays(2));

        assertEquals(List.of(third.getId(), second.getId(), first.getId()), ids(service.active()));
        assertEquals(List.of(third.getId(), first.getId()), ids(service.managed(organizer)));
        assertEquals(3, service.managed(adminUser).size());
        assertTrue(service.managed(alice).isEmpty());

        clock.set(T0.plusDays(1));
        assertEquals(List.of(third.getId(), second.getId()), ids(service.active()));

        dance.setActive(false);
        assertEquals(List.of(third.getId()), ids(service.active()));
    }

    private static List<String> ids(List<Announcement> list) {
        return list.stream().map(Announcement::getId).toList();
    }
}
