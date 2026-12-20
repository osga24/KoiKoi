package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** JSON API 合約（docs/api.md）：登入、401、CSRF、報名與管理。業務規則由 core 的單元測試涵蓋。 */
class ApiTest extends ApiTestSupport {
    @Autowired
    Clock clock;

    @Test
    void anonymousSessionIssuesCsrfCookie() throws Exception {
        Browser b = new Browser();
        b.get("/api/session").andExpect(status().isOk()).andExpect(jsonPath("$.user").value(nullValue()));
        assertThat(b.cookies).containsKey("XSRF-TOKEN");
    }

    @Test
    void protectedEndpointsNeedLoginAndWritesNeedCsrf() throws Exception {
        mvc.perform(get("/api/me/events")).andExpect(status().isUnauthorized()).andExpect(content().string(""));
        mvc.perform(get("/api/events/E1/check-ins/count")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/events")).andExpect(status().isOk());
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"z11398009@yuntech.edu.tw\"}")).andExpect(status().isForbidden());
    }

    @Test
    void codeVerifyWelcomeThenLogout() throws Exception {
        String email = "z11398001@yuntech.edu.tw";
        Browser b = new Browser();
        b.get("/api/session");
        b.post("/api/auth/code", "{\"email\":\"Z11398001@YunTech.edu.tw\"}").andExpect(status().isNoContent());
        String before = b.cookies.get("SESSION").getValue();

        b.post("/api/auth/verify", "{\"code\":\"" + mail.codes.get(email) + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.studentId").value("Z11398001"))
                .andExpect(jsonPath("$.name").value(nullValue()))
                .andExpect(jsonPath("$.needsWelcome").value(true))
                .andExpect(jsonPath("$.admin").value(false));
        assertThat(b.cookies.get("SESSION").getValue()).isNotEqualTo(before);

        b.post("/api/auth/welcome", "{\"name\":\"林小華\",\"consent\":true}")
                .andExpect(jsonPath("$.needsWelcome").value(false))
                .andExpect(jsonPath("$.menu[*].key").value(contains("EXPLORE", "MY_EVENTS", "PROFILE")));
        b.get("/api/session").andExpect(jsonPath("$.user.name").value("林小華"));

        b.post("/api/auth/logout", "").andExpect(status().isNoContent());
        b.get("/api/session").andExpect(jsonPath("$.user").value(nullValue()));
    }

    @Test
    void loginErrorsAreProblemDetails() throws Exception {
        Browser b = new Browser();
        b.get("/api/session");
        b.post("/api/auth/verify", "{\"code\":\"123456\"}").andExpect(status().is(422));

        b.post("/api/auth/code", "{\"email\":\"nobody.staff@yuntech.edu.tw\"}")
                .andExpect(status().is(422))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("EmailNotAllowedException"))
                .andExpect(jsonPath("$.detail").value("此信箱尚未被指派為管理員或主辦者"));
        assertThat(mail.codes).doesNotContainKey("nobody.staff@yuntech.edu.tw");

        b.post("/api/auth/code", "{\"email\":\"z11398003@yuntech.edu.tw\"}").andExpect(status().isNoContent());
        b.post("/api/auth/verify", "{\"code\":\"wrong\"}")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("InvalidOtpException"));
        b.get("/api/me/events").andExpect(status().isUnauthorized());
    }

    @Test
    void aiIsDisabledWithoutApiKey() throws Exception {
        Browser b = login("z11398010@yuntech.edu.tw", "林小安");
        b.get("/api/manage/ai").andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        b.post("/api/manage/ai/description", "{\"unitId\":\"D1\",\"title\":\"社課\"}")
                .andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 功能尚未啟用"));
    }

    @Test
    void adminCreatesUnitOrganizerManagesEventStudentRegisters() throws Exception {
        Browser root = login("koikoi.root@yuntech.edu.tw", "管理員");
        String unit = "{\"name\":\"API 測試社\",\"type\":\"CLUB\",\"description\":\"\",\"color\":\"#336699\"}";
        String unitId = json(root.post("/api/admin/units", unit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.typeLabel").value("社團"))
                .andExpect(jsonPath("$.active").value(true)), "$.id");
        root.post("/api/admin/units/" + unitId + "/members", "{\"email\":\"koikoi.api@yuntech.edu.tw\"}")
                .andExpect(status().isNoContent());

        Browser organizer = login("koikoi.api@yuntech.edu.tw", "社長");
        organizer.post("/api/admin/units", unit).andExpect(status().isForbidden());

        // 前端送 datetime-local 的值（不含秒）；回應是不帶時區、含秒的 ISO 字串
        LocalDateTime start = LocalDateTime.now(clock).plusDays(1).truncatedTo(ChronoUnit.MINUTES);
        String eventId = json(organizer.post("/api/manage/events", """
                {"unitId":"%s","title":"API 茶會","description":"","location":"活動中心",
                 "startTime":"%s","endTime":"%s","capacity":5,"creditHours":1.5}
                """.formatted(unitId, start, start.plusHours(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startTime").value(start + ":00"))
                .andExpect(jsonPath("$.unit.name").value("API 測試社"))
                .andExpect(jsonPath("$.creditHours").value(1.5))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.registration").value(nullValue())), "$.id");
        organizer.get("/api/manage/units").andExpect(jsonPath("$[0].events[0].id").value(eventId));

        Browser student = login("z11398002@yuntech.edu.tw", "陳小美");
        student.get("/api/events/" + eventId)
                .andExpect(jsonPath("$.canRegister").value(true))
                .andExpect(jsonPath("$.canManage").value(false));
        student.post("/api/events/" + eventId + "/registration", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registration.active").value(true))
                .andExpect(jsonPath("$.registered").value(1))
                .andExpect(jsonPath("$.canRegister").value(false))
                .andExpect(jsonPath("$.canCancel").value(true));
        student.get("/api/me/events").andExpect(jsonPath("$[0].event.id").value(eventId));

        organizer.get("/api/manage/events/" + eventId + "/guests")
                .andExpect(jsonPath("$.event.registered").value(1))
                .andExpect(jsonPath("$.guests[0].studentId").value("Z11398002"))
                .andExpect(jsonPath("$.guests[0].checkInType").value(nullValue()));

        student.perform(delete("/api/events/" + eventId + "/registration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registration.active").value(false))
                .andExpect(jsonPath("$.registered").value(0))
                .andExpect(jsonPath("$.canRegister").value(true));
        student.get("/api/me/events").andExpect(jsonPath("$").isEmpty());
    }
}
