package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import koikoi.core.event.Event;
import koikoi.core.event.EventDetails;
import koikoi.core.repository.UserRepository;
import koikoi.core.service.AuthService;
import koikoi.core.service.EventService;
import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.User;

/** 從登入到掃描報到的完整流程，全部經過 JSON API（帶 XSRF cookie 與標頭）。 */
class CheckInFlowTest extends ApiTestSupport {
    @Autowired
    AuthService auth;
    @Autowired
    UserRepository users;
    @Autowired
    UnitService units;
    @Autowired
    EventService events;
    @Autowired
    Clock clock;

    @Test
    void organizerScansStudentRollingCode() throws Exception {
        Browser admin = login("koikoi.admin@yuntech.edu.tw", "管理員");
        User adminUser = userOf("koikoi.admin@yuntech.edu.tw");
        Unit club = units.create(adminUser, "流程測試社", UnitType.CLUB, "", "#336699");
        units.addMember(adminUser, club.getId(), "koikoi.flow@yuntech.edu.tw");

        Browser organizer = login("koikoi.flow@yuntech.edu.tw", "社長");
        LocalDateTime start = LocalDateTime.now(clock).plusMinutes(30);
        Event event = events.create(userOf("koikoi.flow@yuntech.edu.tw"), club.getId(),
                new EventDetails("迎新茶會", "", "活動中心", start, start.plusHours(2), 10, null, null, null, null, null, null, null));
        String base = "/api/events/" + event.getId();

        Browser student = login("z11399001@yuntech.edu.tw", "王小明");
        student.post(base + "/registration", "").andExpect(status().isOk());

        String code = json(student.get("/api/ticket/code").andExpect(status().isOk()), "$.code");
        assertThat(code).startsWith("KOI1.");

        String body = "{\"code\":\"" + code + "\"}";
        organizer.post(base + "/check-ins", body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value("Z11399001"))
                .andExpect(jsonPath("$.name").value("王小明"))
                .andExpect(jsonPath("$.checkedIn").value(1));

        // 同一個碼再掃一次：直接顯示已報到
        organizer.post(base + "/check-ins", body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AlreadyCheckedInException"))
                .andExpect(jsonPath("$.result.studentId").value("Z11399001"));

        organizer.get(base + "/check-ins/count")
                .andExpect(jsonPath("$.checkedIn").value(1))
                .andExpect(jsonPath("$.registered").value(1));
        student.get("/api/me/events").andExpect(jsonPath("$[0].checkedInAt").isString());

        // 學生不能看報到人數；管理員可以
        student.get(base + "/check-ins/count").andExpect(status().isForbidden());
        admin.get(base + "/check-ins/count").andExpect(status().isOk());

        byte[] csv = organizer.get("/api/manage/events/" + event.getId() + "/guests.csv")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFF學號,姓名,Email");
        assertThat(text).contains("Z11399001", "王小明", "掃描");
    }

    private User userOf(String email) {
        return auth.findUser(users.findByEmail(email).orElseThrow().getId()).orElseThrow();
    }
}
