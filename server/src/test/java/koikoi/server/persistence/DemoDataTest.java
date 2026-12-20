package koikoi.server.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;

import koikoi.core.announcement.Announcement;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.profile.ParticipationSummary;
import koikoi.core.repository.AnnouncementRepository;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.UserRepository;
import koikoi.core.unit.Unit;
import koikoi.core.user.Student;

/** 開發模式的 Flyway 設定會載入 db/seed 示範資料。 */
@SpringBootTest
@ActiveProfiles("dev")
@Import(TestDatabase.class)
class DemoDataTest {
    private static final List<String> TABLES = List.of("users", "units", "unit_members", "events", "registrations",
            "announcements");

    @Autowired
    JdbcClient jdbc;
    @Autowired
    DataSource dataSource;
    @Autowired
    UserRepository users;
    @Autowired
    EventRepository events;
    @Autowired
    RegistrationRepository registrations;
    @Autowired
    MemberRepository members;
    @Autowired
    AnnouncementRepository announcements;

    @Test
    void seedIsLoadedAndCanRunAgain() {
        List<Integer> before = counts();
        assertThat(before).containsExactly(6, 4, 2, 7, 10, 3);

        new ResourceDatabasePopulator(new ClassPathResource("db/seed/R__demo_data.sql")).execute(dataSource);
        assertThat(counts()).isEqualTo(before);
        assertThat(users.nextId()).doesNotStartWith("U0");
    }

    @Test
    void seedFitsTheDemo() {
        LocalDateTime now = LocalDateTime.now(JdbcRepository.ZONE);
        assertThat(events.findById("E0001").orElseThrow().isCheckInOpen(now)).isTrue();
        assertThat(events.findById("E0004").orElseThrow().remainingSeats()).isEqualTo(1);
        assertThat(events.findUpcoming(now)).extracting(Event::getId)
                .containsExactly("E0001", "E0002", "E0003", "E0007", "E0004", "E0005");
        assertThat(events.findById("E0007").orElseThrow().getInviteCode()).isEqualTo("CPR2026");
        assertThat(events.findById("E0002").orElseThrow().getCategory()).isEqualTo(EventCategory.LECTURE);
        assertThat(events.findById("E0005").orElseThrow().getCategory()).isEqualTo(EventCategory.OTHER);
        assertThat(announcements.findShownOn(now.toLocalDate())).extracting(Announcement::getId)
                .containsExactly("A0003", "A0002", "A0001");

        assertThat(members.isAdmin("koikoi.admin@yuntech.edu.tw")).isTrue();
        assertThat(members.unitsOf("koikoi.osa@yuntech.edu.tw")).extracting(Unit::getName).containsExactly("課外活動指導組");
        assertThat(members.unitsOf("z11300001@yuntech.edu.tw")).extracting(Unit::getName).containsExactly("吉他社");

        Student attended = (Student) users.findByEmail("z11300002@yuntech.edu.tw").orElseThrow();
        assertThat(attended.needsWelcome()).isFalse();
        assertThat(ParticipationSummary.of(registrations.findByStudent(attended), now).attended())
                .extracting(r -> r.getEvent().getId()).containsExactly("E0006");

        Student absent = (Student) users.findByEmail("z11300003@yuntech.edu.tw").orElseThrow();
        assertThat(ParticipationSummary.of(registrations.findByStudent(absent), now).absent())
                .extracting(r -> r.getEvent().getId()).containsExactly("E0006");
    }

    private List<Integer> counts() {
        return TABLES.stream()
                .map(t -> jdbc.sql("SELECT count(*) FROM " + t).query(Integer.class).single())
                .toList();
    }
}
