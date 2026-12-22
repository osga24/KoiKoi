package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.AdminRole;
import koikoi.core.user.Staff;

/** JSON API 合約（docs/api.md）：登入、401、CSRF、報名與管理。業務規則由 core 的單元測試涵蓋。 */
class ApiTest extends ApiTestSupport {
    @Autowired
    Clock clock;
    @Autowired
    UnitService units;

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
        b.get("/api/manage/ai").andExpect(status().isOk()).andExpect(jsonPath("$.text").value(false))
                .andExpect(jsonPath("$.image").value(false));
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
                 "startTime":"%s","endTime":"%s","capacity":5,"creditHours":1.5,
                 "coverColor":"#AA3366","coverLayout":"POSTER"}
                """.formatted(unitId, start, start.plusHours(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startTime").value(start + ":00"))
                .andExpect(jsonPath("$.coverLayout").value("POSTER"))
                .andExpect(jsonPath("$.unit.name").value("API 測試社"))
                .andExpect(jsonPath("$.creditHours").value(1.5))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.registration").value(nullValue())), "$.id");
        organizer.get("/api/manage/units").andExpect(jsonPath("$[0].events[0].id").value(eventId));

        Browser student = login("z11398002@yuntech.edu.tw", "陳小美");
        // 列表自己畫縮圖：有圖示用圖示，沒有就用封面顏色
        student.get("/api/events")
                .andExpect(jsonPath("$[?(@.id == '" + eventId + "')].imageId").value(contains(nullValue())))
                .andExpect(jsonPath("$[?(@.id == '" + eventId + "')].coverColor").value(contains("#aa3366")));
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

    @Test
    void privateEventIsHiddenAndNeedsInviteCode() throws Exception {
        Staff admin = new Staff("api-admin", "koikoi.apiadmin@yuntech.edu.tw", "管理員", null, null);
        admin.replaceRoles(List.of(new AdminRole()));
        Unit club = units.create(admin, "私人活動社", UnitType.CLUB, "", "#336699");
        units.addMember(admin, club.getId(), "koikoi.invite@yuntech.edu.tw");
        Browser organizer = login("koikoi.invite@yuntech.edu.tw", "社長");

        LocalDateTime start = LocalDateTime.now(clock).plusDays(1).truncatedTo(ChronoUnit.MINUTES);
        String eventId = json(organizer.post("/api/manage/events", """
                {"unitId":"%s","title":"CPR 課程","description":"","location":"活動中心",
                 "startTime":"%s","endTime":"%s","capacity":5,"inviteCode":"CPR2026"}
                """.formatted(club.getId(), start, start.plusHours(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteOnly").value(true))
                .andExpect(jsonPath("$.inviteCode").value("CPR2026")), "$.id");
        organizer.get("/api/manage/units").andExpect(jsonPath("$[0].events[*].id").value(hasItem(eventId)));

        Browser student = login("z11398004@yuntech.edu.tw", "張小芳");
        assertThat(json(student.get("/api/events").andExpect(status().isOk()), "$[*].id")).doesNotContain(eventId);
        assertThat(json(student.get("/api/units/" + club.getId()).andExpect(status().isOk()), "$.events"))
                .doesNotContain(eventId);
        // 邀請碼只給主辦者，不能從活動頁外洩
        student.get("/api/events/" + eventId)
                .andExpect(jsonPath("$.inviteOnly").value(true))
                .andExpect(jsonPath("$.inviteCode").value(nullValue()));

        String registration = "/api/events/" + eventId + "/registration";
        student.post(registration, "").andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("請輸入邀請碼"));
        student.post(registration, "{\"inviteCode\":\"WRONG1\"}").andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("邀請碼不正確"));
        student.post(registration, "{\"inviteCode\":\" cpr2026 \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registration.active").value(true))
                .andExpect(jsonPath("$.inviteCode").value(nullValue()));
    }

    @Test
    void categoriesAndCategoryFilter() throws Exception {
        mvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$[0].id").value("LECTURE"))
                .andExpect(jsonPath("$[0].label").value("講座"))
                .andExpect(jsonPath("$[8].id").value("OTHER"));

        Staff admin = admin("api-category-admin");
        Unit club = units.create(admin, "分類社", UnitType.CLUB, "", "#336699");
        units.addMember(admin, club.getId(), "koikoi.category@yuntech.edu.tw");
        Browser organizer = login("koikoi.category@yuntech.edu.tw", "社長");
        LocalDateTime start = LocalDateTime.now(clock).plusDays(1).truncatedTo(ChronoUnit.MINUTES);
        String event = """
                {"unitId":"%s","title":"分類茶會","description":"","location":"活動中心",
                 "startTime":"%s","endTime":"%s","capacity":5%s}
                """;
        String workshop = json(organizer.post("/api/manage/events",
                        event.formatted(club.getId(), start, start.plusHours(2), ",\"category\":\"WORKSHOP\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("WORKSHOP"))
                .andExpect(jsonPath("$.categoryLabel").value("工作坊")), "$.id");
        String other = json(organizer.post("/api/manage/events",
                        event.formatted(club.getId(), start, start.plusHours(2), ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("OTHER"))
                .andExpect(jsonPath("$.categoryLabel").value("其他")), "$.id");

        mvc.perform(get("/api/events").param("unitId", club.getId()))
                .andExpect(jsonPath("$[*].id").value(containsInAnyOrder(workshop, other)));
        mvc.perform(get("/api/events").param("q", "分類茶會").param("category", "WORKSHOP"))
                .andExpect(jsonPath("$[*].id").value(contains(workshop)));
        mvc.perform(get("/api/events").param("category", "NOPE"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("參數格式不正確"));
    }

    @Test
    void organizerPostsAndDeletesAnnouncementsOfOwnUnit() throws Exception {
        Staff admin = admin("api-announcement-admin");
        Unit club = units.create(admin, "公告社", UnitType.CLUB, "", "#336699");
        Unit rivalClub = units.create(admin, "公告別社", UnitType.CLUB, "", "#336699");
        units.addMember(admin, club.getId(), "koikoi.notice@yuntech.edu.tw");
        units.addMember(admin, rivalClub.getId(), "koikoi.rival@yuntech.edu.tw");
        Browser organizer = login("koikoi.notice@yuntech.edu.tw", "社長");

        LocalDate until = LocalDate.now(clock).plusDays(7);
        String input = """
                {"unitId":"%s","title":" 社課暫停 ","body":"下週社課暫停一次。","showUntil":"%s"}
                """.formatted(club.getId(), until);
        String id = json(organizer.post("/api/manage/announcements", input)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("社課暫停"))
                .andExpect(jsonPath("$.body").value("下週社課暫停一次。"))
                .andExpect(jsonPath("$.unit.id").value(club.getId()))
                .andExpect(jsonPath("$.unit.name").value("公告社"))
                .andExpect(jsonPath("$.unit.color").value("#336699"))
                .andExpect(jsonPath("$.showUntil").value(until.toString()))
                .andExpect(jsonPath("$.createdAt").isString()), "$.id");
        mvc.perform(get("/api/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem(id)));
        organizer.get("/api/manage/announcements").andExpect(jsonPath("$[*].id").value(contains(id)));
        organizer.post("/api/manage/announcements", input.replace(until.toString(), until.plusDays(60).toString()))
                .andExpect(status().is(422));

        Browser student = login("z11398005@yuntech.edu.tw", "李小青");
        student.post("/api/manage/announcements", input).andExpect(status().isForbidden());
        student.perform(delete("/api/manage/announcements/" + id)).andExpect(status().isForbidden());
        Browser rival = login("koikoi.rival@yuntech.edu.tw", "別社社長");
        rival.post("/api/manage/announcements", input).andExpect(status().isForbidden());
        rival.perform(delete("/api/manage/announcements/" + id)).andExpect(status().isForbidden());
        rival.get("/api/manage/announcements").andExpect(jsonPath("$").isEmpty());

        organizer.perform(delete("/api/manage/announcements/" + id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/announcements")).andExpect(jsonPath("$[*].id").value(not(hasItem(id))));
        organizer.perform(delete("/api/manage/announcements/" + id)).andExpect(status().isNotFound());
    }

    /** 不經過登入的管理員，只用來直接呼叫 UnitService 建立測試單位。 */
    private static Staff admin(String id) {
        Staff admin = new Staff(id, id + "@yuntech.edu.tw", "管理員", null, null);
        admin.replaceRoles(List.of(new AdminRole()));
        return admin;
    }
}
