package koikoi.server.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import koikoi.core.announcement.Announcement;
import koikoi.core.audit.AuditLog;
import koikoi.core.checkin.Ticket;
import koikoi.core.event.CheckInType;
import koikoi.core.event.CoverLayout;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventDetails;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.exception.EventFullException;
import koikoi.core.profile.Certificate;
import koikoi.core.repository.AnnouncementRepository;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.TicketRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UnitRepository;
import koikoi.core.repository.UserRepository;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;
import koikoi.core.unit.UnitType;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

@SpringBootTest(properties = "koikoi.admin-emails= Boss@Test.TW , ,second@test.tw")
@Import(TestDatabase.class)
class JdbcRepositoryTest {
    /** 資料庫只存到微秒，比對時間前先截掉。 */
    private static final LocalDateTime NOW = LocalDateTime.now(JdbcRepository.ZONE).truncatedTo(ChronoUnit.SECONDS);

    @Autowired
    UserRepository users;
    @Autowired
    UnitRepository units;
    @Autowired
    MemberRepository members;
    @Autowired
    EventRepository events;
    @Autowired
    RegistrationRepository registrations;
    @Autowired
    TicketRepository tickets;
    @Autowired
    AnnouncementRepository announcements;
    @Autowired
    TransactionRunner tx;
    @Autowired
    AuditLog audit;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    Flyway flyway;

    @Test
    void flywayAppliesSchema() {
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("11");
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void userSaveAndFind() {
        String id = users.nextId();
        assertThat(id).matches("U[0-9A-HJKMNP-TV-Z]{16}");
        assertThat(users.nextId()).isNotEqualTo(id);
        assertThat(events.nextId()).matches("E[0-9A-HJKMNP-TV-Z]{16}");

        users.save(new Student(id, id.toLowerCase() + "@test.tw", "S" + id, null, null, NOW));
        User loaded = users.findByEmail(id.toLowerCase() + "@test.tw").orElseThrow();
        assertThat(loaded).isInstanceOf(Student.class);
        assertThat(((Student) loaded).getStudentId()).isEqualTo("S" + id);
        assertThat(loaded.needsWelcome()).isTrue();
        assertThat(loaded.getRoles()).isEmpty();

        loaded.completeWelcome(" 王小明 ", NOW);
        users.save(loaded);
        User again = users.findById(id).orElseThrow();
        assertThat(again.getName()).isEqualTo("王小明");
        assertThat(again.getConsentAt()).isEqualTo(NOW);
        assertThat(again.getCreatedAt()).isEqualTo(NOW);
        assertThat(again.getBio()).isEmpty();
        assertThat(again.isPublicProfile()).isFalse();

        again.editProfile("王小明", "吉他社", true, "ming_" + id.substring(1, 6).toLowerCase());
        users.save(again);
        assertThat(users.findById(id).orElseThrow()).returns("吉他社", User::getBio)
                .returns(true, User::isPublicProfile).returns(null, User::getAvatarId);
        assertThat(users.findByHandle(again.getHandle()).orElseThrow().getId()).isEqualTo(id);

        Staff staff = staff();
        assertThat(users.findById(staff.getId()).orElseThrow()).isInstanceOf(Staff.class);
        assertThat(users.findByEmail("nobody@test.tw")).isEmpty();

        users.delete(staff.getId());
        assertThat(users.findById(staff.getId())).isEmpty();
    }

    @Test
    void unitsAndMembers() {
        Unit unit = unit();
        Unit loaded = units.findByName(unit.getName()).orElseThrow();
        assertThat(loaded.getId()).isEqualTo(unit.getId());
        assertThat(loaded.getType()).isEqualTo(UnitType.CLUB);
        assertThat(loaded.getColor()).isEqualTo("#aabbcc");
        assertThat(units.findAll()).contains(unit);

        unit.setActive(false);
        units.save(unit);
        assertThat(units.findById(unit.getId()).orElseThrow().isActive()).isFalse();

        String email = unit.getId().toLowerCase() + "@test.tw";
        UnitMember member = new UnitMember(unit.getId(), email, "U1", NOW);
        members.add(member);
        members.add(member);
        assertThat(members.exists(unit.getId(), email)).isTrue();
        assertThat(members.unitsOf(email)).containsExactly(unit);
        assertThat(members.membersOf(unit.getId())).containsExactly(member);

        members.remove(unit.getId(), email);
        assertThat(members.exists(unit.getId(), email)).isFalse();
        assertThat(members.unitsOf(email)).isEmpty();
    }

    @Test
    void adminsFromConfigAndTable() {
        assertThat(members.isAdmin("boss@test.tw")).isTrue();
        assertThat(members.isAdmin(" BOSS@test.tw ")).isTrue();
        assertThat(members.isAdmin("second@test.tw")).isTrue();
        assertThat(members.isAdmin("granted@test.tw")).isFalse();

        jdbc.sql("INSERT INTO admins (email, granted_by, granted_at) VALUES ('granted@test.tw', 'U1', now())").update();
        assertThat(members.isAdmin("granted@test.tw")).isTrue();
    }

    @Test
    void eventFindByIdCarriesCountsButNotRegistrations() {
        Unit unit = unit();
        Staff organizer = staff();
        Event event = event(unit, organizer, 10, NOW.plusDays(1));
        Registration checkedIn = register(student(), event.getId());
        register(student(), event.getId());
        checkedIn.checkIn(organizer, CheckInType.MANUAL, NOW);
        assertThat(registrations.markCheckedIn(checkedIn)).isTrue();

        Event loaded = events.findById(event.getId()).orElseThrow();
        assertThat(loaded.getTitle()).isEqualTo("測試活動");
        assertThat(loaded.getStartTime()).isEqualTo(NOW.plusDays(1));
        assertThat(loaded.getCreditHours()).isEqualByComparingTo("1.5");
        assertThat(loaded.getUnit().getName()).isEqualTo(unit.getName());
        assertThat(loaded.getCreatedBy()).isEqualTo(organizer.getId());
        assertThat(loaded.registeredCount()).isEqualTo(2);
        assertThat(loaded.checkedInCount()).isEqualTo(1);
        assertThatThrownBy(loaded::activeRegistrations).isInstanceOf(IllegalStateException.class);

        assertThat(events.findByUnit(unit.getId())).containsExactly(event);
        assertThat(events.findUpcoming(NOW)).contains(event);
        assertThat(events.findUpcoming(NOW.plusDays(2))).doesNotContain(event);

        tx.inTransaction(() -> {
            Event locked = events.findForUpdate(event.getId()).orElseThrow();
            locked.markCancelled(NOW);
            events.save(locked);
        });
        assertThat(events.findById(event.getId()).orElseThrow().isCancelled()).isTrue();
        assertThat(events.findUpcoming(NOW)).doesNotContain(event);
        assertThat(events.findById("E0")).isEmpty();
    }

    @Test
    void eventImageAndInviteCodeRoundTrip() {
        Staff organizer = staff();
        jdbc.sql("INSERT INTO images (id, created_by, created_at, content_type, content) VALUES"
                + " ('IMG-ROUND-TRIP', :by, now(), 'image/png', :png),"
                + " ('BAN-ROUND-TRIP', :by, now(), 'image/png', :png)")
                .param("by", organizer.getId()).param("png", new byte[] {1}).update();
        Event event = event(unit(), organizer, 10, NOW.plusDays(1));
        assertThat(events.findById(event.getId()).orElseThrow().getImageId()).isNull();
        assertThat(events.findById(event.getId()).orElseThrow().getCoverLayout()).isEqualTo(CoverLayout.SPLIT);
        assertThat(events.findById(event.getId()).orElseThrow().getCategory()).isEqualTo(EventCategory.OTHER);

        event.edit(new EventDetails("測試活動", "", "活動中心", event.getStartTime(), event.getEndTime(), 10, null,
                "IMG-ROUND-TRIP", "BAN-ROUND-TRIP", "#AA3366", CoverLayout.POSTER, "CPR2026", EventCategory.SPORTS),
                NOW);
        events.save(event);

        Event loaded = events.findById(event.getId()).orElseThrow();
        assertThat(loaded.getImageId()).isEqualTo("IMG-ROUND-TRIP");
        assertThat(loaded.getBannerId()).isEqualTo("BAN-ROUND-TRIP");
        assertThat(loaded.getCoverColor()).isEqualTo("#aa3366");
        assertThat(loaded.getCoverLayout()).isEqualTo(CoverLayout.POSTER);
        assertThat(loaded.getInviteCode()).isEqualTo("CPR2026");
        assertThat(loaded.getCategory()).isEqualTo(EventCategory.SPORTS);
    }

    @Test
    void findForUpdateAttachesRegistrations() {
        Staff organizer = staff();
        Event event = event(unit(), organizer, 10, NOW.plusDays(1));
        Student a = student();
        Student b = student();
        Registration ra = register(a, event.getId());
        register(b, event.getId());
        ra.checkIn(organizer, CheckInType.QR, NOW);
        registrations.markCheckedIn(ra);

        tx.inTransaction(() -> {
            Event locked = events.findForUpdate(event.getId()).orElseThrow();
            assertThat(locked.activeRegistrations()).hasSize(2)
                    .allSatisfy(r -> assertThat(r.getEvent()).isSameAs(locked));
            Registration loaded = locked.registrationOf(a).orElseThrow();
            assertThat(loaded.getStudent().getStudentId()).isEqualTo(a.getStudentId());
            assertThat(loaded.getCheckedInAt()).isEqualTo(NOW);
            assertThat(loaded.getCheckInType()).isEqualTo(CheckInType.QR);
            assertThat(loaded.getCheckedInBy()).isInstanceOf(Staff.class).isEqualTo(organizer);
            assertThat(locked.registrationOf(b).orElseThrow().getCheckedInBy()).isNull();
        });
        assertThat(events.findForUpdate("E0")).isEmpty();
    }

    @Test
    void registrationUpsertAndCheckInOnce() {
        Staff organizer = staff();
        Event event = event(unit(), organizer, 10, NOW.plusDays(1));
        Student student = student();
        register(student, event.getId());

        tx.inTransaction(() -> {
            Event locked = events.findForUpdate(event.getId()).orElseThrow();
            student.cancelEvent(locked, NOW.plusMinutes(1));
            registrations.save(locked.registrationOf(student).orElseThrow());
        });
        Registration cancelled = registrationOf(event.getId(), student);
        assertThat(cancelled.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);
        assertThat(cancelled.getCancelledAt()).isEqualTo(NOW.plusMinutes(1));

        Registration again = register(student, event.getId());
        assertThat(registrationOf(event.getId(), student).getStatus()).isEqualTo(RegistrationStatus.REGISTERED);
        assertThat(registrationOf(event.getId(), student).getCancelledAt()).isNull();

        again.checkIn(organizer, CheckInType.QR, NOW);
        assertThat(registrations.markCheckedIn(again)).isTrue();
        assertThat(registrations.markCheckedIn(again)).isFalse();
        assertThat(events.findById(event.getId()).orElseThrow().checkedInCount()).isEqualTo(1);
    }

    @Test
    void ticketMarkUsedOnlyMovesForward() {
        Student owner = student();
        Ticket ticket = Ticket.issue(owner);
        tickets.save(ticket);

        Ticket loaded = tickets.findById(ticket.getTicketId()).orElseThrow();
        assertThat(loaded.getOwner().getStudentId()).isEqualTo(owner.getStudentId());
        assertThat(loaded.getLastUsedStep()).isZero();
        assertThat(tickets.findByOwner(owner).orElseThrow().getOwner()).isSameAs(owner);
        assertThat(tickets.findByOwner(student())).isEmpty();

        assertThat(tickets.markUsed(ticket, 5)).isTrue();
        assertThat(tickets.markUsed(ticket, 5)).isFalse();
        assertThat(tickets.markUsed(ticket, 4)).isFalse();
        assertThat(tickets.markUsed(ticket, 6)).isTrue();
        assertThat(tickets.findById(ticket.getTicketId()).orElseThrow().getLastUsedStep()).isEqualTo(6);
    }

    @Test
    void findByStudentLoadsEventsAndUnits() {
        Unit unit = unit();
        Staff organizer = staff();
        Student student = student();
        Event past = event(unit, organizer, 10, NOW.minusDays(3));
        Event future = event(unit, organizer, 10, NOW.plusDays(3));
        Registration attended = new Registration(past, student, RegistrationStatus.REGISTERED,
                NOW.minusDays(4), null, NOW.minusDays(3), CheckInType.MANUAL, organizer);
        registrations.save(attended);
        register(student, future.getId());

        List<Registration> found = registrations.findByStudent(student);
        assertThat(found).extracting(r -> r.getEvent().getId()).containsExactly(past.getId(), future.getId());
        assertThat(found).allSatisfy(r -> {
            assertThat(r.getStudent()).isSameAs(student);
            assertThat(r.getEvent().getUnit().getName()).isEqualTo(unit.getName());
        });
        assertThat(found.getFirst().getCheckedInBy()).isEqualTo(organizer);
        assertThat(found.getFirst().getEvent().checkedInCount()).isEqualTo(1);
        assertThat(found.get(1).isCheckedIn()).isFalse();
        assertThat(registrations.findByStudent(student())).isEmpty();
    }

    @Test
    void certificateIssuedOnceAndSurvivesSave() {
        Staff organizer = staff();
        Event event = event(unit(), organizer, 10, NOW.minusDays(1));
        Registration r = new Registration(event, student(), RegistrationStatus.REGISTERED,
                NOW.minusDays(2), null, NOW.minusDays(1), CheckInType.MANUAL, organizer);
        registrations.save(r);

        Certificate first = registrations.issueCertificate(r, NOW);
        assertThat(first.code()).matches("C[0-9A-Z]{16}");
        assertThat(first.issuedAt()).isEqualTo(NOW);
        registrations.save(r);
        assertThat(registrations.issueCertificate(r, NOW.plusDays(1))).isEqualTo(first);
        assertThat(registrations.findCertificate(first.code())).contains(first);
        assertThat(registrations.findCertificate("C0")).isEmpty();
    }

    @Test
    void announcementSaveFindAndDelete() {
        Unit unit = unit();
        Staff organizer = staff();
        LocalDate today = NOW.toLocalDate();
        Announcement expired = new Announcement(announcements.nextId(), unit, "過期", "", today.minusDays(1),
                organizer.getId(), NOW.minusDays(3));
        Announcement older = new Announcement(announcements.nextId(), unit, "較早", "內容", today,
                organizer.getId(), NOW.minusHours(1));
        Announcement newer = new Announcement(announcements.nextId(), unit, "較新", "", today.plusDays(7),
                organizer.getId(), NOW);
        List.of(expired, older, newer).forEach(announcements::save);

        assertThat(older.getId()).matches("A\\d+");
        Announcement loaded = announcements.findById(older.getId()).orElseThrow();
        assertThat(loaded).returns("較早", Announcement::getTitle).returns("內容", Announcement::getBody)
                .returns(today, Announcement::getShowUntil).returns(organizer.getId(), Announcement::getCreatedBy)
                .returns(NOW.minusHours(1), Announcement::getCreatedAt);
        assertThat(loaded.getUnit().getName()).isEqualTo(unit.getName());
        assertThat(announcements.findShownOn(today)).extracting(Announcement::getId)
                .containsSubsequence(newer.getId(), older.getId()).doesNotContain(expired.getId());

        announcements.delete(older.getId());
        assertThat(announcements.findById(older.getId())).isEmpty();
    }

    @Test
    void auditAppendsRow() {
        Staff actor = staff();
        audit.append(actor, "TEST_ACTION", "E1", "說明");
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE actor = :actor AND action = 'TEST_ACTION'"
                + " AND target = 'E1' AND detail = '說明' AND time IS NOT NULL")
                .param("actor", actor.getId()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void transactionRollsBackOnException() {
        Student student = student();
        assertThatThrownBy(() -> tx.inTransaction(() -> {
            student.rename("新名字");
            users.save(student);
            throw new IllegalStateException("復原");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(users.findById(student.getId()).orElseThrow().getName()).isNotEqualTo("新名字");
    }

    @Test
    void concurrentRegistrationsNeverExceedCapacity() throws Exception {
        Event event = event(unit(), staff(), 5, NOW.plusDays(1));
        List<Student> students = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            students.add(student());
        }
        AtomicInteger full = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(students.size());
        try {
            List<Future<?>> results = new ArrayList<>();
            for (Student s : students) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        register(s, event.getId());
                    } catch (EventFullException e) {
                        full.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : results) {
                f.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(full.get()).isEqualTo(15);
        assertThat(events.findById(event.getId()).orElseThrow().registeredCount()).isEqualTo(5);
        assertThat(jdbc.sql("SELECT count(*) FROM registrations WHERE event_id = :id AND status = 'REGISTERED'")
                .param("id", event.getId()).query(Integer.class).single()).isEqualTo(5);
    }

    private Registration register(Student student, String eventId) {
        return tx.inTransaction(() -> {
            Registration r = student.registerEvent(events.findForUpdate(eventId).orElseThrow(), NOW);
            registrations.save(r);
            return r;
        });
    }

    private Registration registrationOf(String eventId, Student student) {
        return tx.inTransaction(() -> events.findForUpdate(eventId).orElseThrow().registrationOf(student).orElseThrow());
    }

    private Student student() {
        String id = users.nextId();
        Student s = new Student(id, id.toLowerCase() + "@test.tw", "S" + id, "學生" + id, NOW, NOW);
        users.save(s);
        return s;
    }

    private Staff staff() {
        String id = users.nextId();
        Staff s = new Staff(id, id.toLowerCase() + "@test.tw", "職員" + id, NOW, NOW);
        users.save(s);
        return s;
    }

    private Unit unit() {
        String id = units.nextId();
        Unit unit = new Unit(id, "單位" + id, UnitType.CLUB, "說明", "#AABBCC", true, NOW);
        units.save(unit);
        return unit;
    }

    /** 用載入用的建構子，才能建立已經開始的活動。 */
    private Event event(Unit unit, User creator, int capacity, LocalDateTime start) {
        Event event = new Event(events.nextId(), unit, new EventDetails("測試活動", "", "活動中心",
                start, start.plusHours(2), capacity, new BigDecimal("1.5"), null, null, null, null, null, null), false,
                creator.getId(), NOW, NOW, 0, 0);
        events.save(event);
        return event;
    }
}
