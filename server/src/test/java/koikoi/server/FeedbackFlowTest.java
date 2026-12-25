package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.EventDetails;
import koikoi.core.event.Registration;
import koikoi.core.event.RegistrationStatus;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.UnitRepository;
import koikoi.core.repository.UserRepository;
import koikoi.core.service.AuthService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;
import koikoi.core.unit.UnitType;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 回饋問卷：主辦者建立題目、開放填寫、要求填完才發參與證明，報到過的學生填寫後取得證明，主辦者看統計、匯出、停止，最後刪除。 */
class FeedbackFlowTest extends ApiTestSupport {
    @Autowired
    AuthService auth;
    @Autowired
    UserRepository users;
    @Autowired
    UnitRepository unitRepository;
    @Autowired
    MemberRepository members;
    @Autowired
    EventRepository events;
    @Autowired
    RegistrationRepository registrations;
    @Autowired
    Clock clock;

    @Test
    void organizerCollectsFeedbackFromAttendees() throws Exception {
        // 兩個管理員信箱別的測試都登入過了（60 秒內不能再寄驗證碼），單位和主辦者直接寫進資料庫
        LocalDateTime now = LocalDateTime.now(clock);
        Unit club = new Unit(unitRepository.nextId(), "回饋測試社", UnitType.CLUB, "", "#336699", true, now);
        unitRepository.save(club);
        members.add(new UnitMember(club.getId(), "koikoi.feedback@yuntech.edu.tw", "test", now));
        Browser organizer = login("koikoi.feedback@yuntech.edu.tw", "社長");
        Browser alice = login("z11399201@yuntech.edu.tw", "王小明");
        Browser bob = login("z11399202@yuntech.edu.tw", "李小華");

        // 已經結束的活動不能從 API 建立，也直接寫進資料庫
        LocalDateTime start = now.minusHours(3);
        User host = userOf("koikoi.feedback@yuntech.edu.tw");
        Event event = new Event(events.nextId(), club, new EventDetails("期末成發", "", "活動中心", start,
                start.plusHours(2), 10, null, null, null, null, null, null, null), false, host.getId(), now, now, 0, 0);
        events.save(event);
        registrations.save(new Registration(event, (Student) userOf("z11399201@yuntech.edu.tw"),
                RegistrationStatus.REGISTERED, start.minusDays(1), null, start, CheckInType.MANUAL, host));
        registrations.save(new Registration(event, (Student) userOf("z11399202@yuntech.edu.tw"),
                RegistrationStatus.REGISTERED, start.minusDays(1), null, null, null, null));
        String manage = "/api/manage/events/" + event.getId() + "/feedback";
        String form = "/api/events/" + event.getId() + "/feedback";

        organizer.get(manage).andExpect(status().isOk())
                .andExpect(jsonPath("$.survey").isEmpty())
                .andExpect(jsonPath("$.eligible").value(1));
        alice.get(form).andExpect(status().isNotFound());
        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.feedback").isEmpty());

        String questions = """
                {"questions":[
                  {"type":"RATING","title":"滿意度","required":true,"options":[]},
                  {"type":"MULTI","title":"喜歡的部分","required":false,"options":["講者","點心"]}]}""";
        organizer.perform(put(manage, questions)).andExpect(status().isOk())
                .andExpect(jsonPath("$.survey.questions.length()").value(2))
                .andExpect(jsonPath("$.survey.locked").value(false));
        alice.perform(put(manage, questions)).andExpect(status().isForbidden());
        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.feedback").value("NOT_YET"));
        alice.get("/api/me/feedback").andExpect(jsonPath("$.length()").value(0));

        alice.post(manage + "/open", "").andExpect(status().isForbidden());
        organizer.post(manage + "/open", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.survey.openedAt").isNotEmpty())
                .andExpect(jsonPath("$.survey.closedAt").isEmpty());
        organizer.post(manage + "/open", "").andExpect(status().isUnprocessableContent());

        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.feedback").value("OPEN"));
        alice.get("/api/me/feedback").andExpect(jsonPath("$[0].id").value(event.getId()));
        bob.get(form).andExpect(jsonPath("$.state").value("NOT_ELIGIBLE"));
        bob.post(form, "{\"answers\":[[\"5\"],[]]}").andExpect(status().isUnprocessableContent());

        // 活動已結束：主辦者要求填完問卷才發參與證明，沒填之前拿不到
        String certificate = "/api/events/" + event.getId() + "/certificate";
        alice.perform(put(manage + "/certificate", "{\"required\":true}")).andExpect(status().isForbidden());
        organizer.perform(put(manage + "/certificate", "{\"required\":true}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.survey.requiredForCertificate").value(true));
        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.certificate").value("NEEDS_FEEDBACK"));
        String inProfile = "$.semesters[*].events[?(@.id == '" + event.getId() + "')].certificate";
        alice.get("/api/me/profile").andExpect(jsonPath(inProfile).value("NEEDS_FEEDBACK"));
        alice.post(certificate, "").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("填寫回饋問卷後才能取得參與證明"));
        bob.get("/api/events/" + event.getId()).andExpect(jsonPath("$.certificate").isEmpty());
        bob.post(certificate, "").andExpect(status().isUnprocessableContent());

        alice.post(form, "{\"answers\":[[],[]]}").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("第 1 題必填"));
        alice.post(form, "{\"answers\":[[\"5\"],[\"點心\",\"講者\"]]}").andExpect(status().isNoContent());
        alice.post(form, "{\"answers\":[[\"4\"],[]]}").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("已經填寫過了"));
        alice.get(form).andExpect(jsonPath("$.state").value("ANSWERED"));
        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.certificate").value("AVAILABLE"));
        alice.get("/api/me/profile").andExpect(jsonPath(inProfile).value("AVAILABLE"));
        String code = json(alice.post(certificate, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true)), "$.code");
        alice.post(certificate, "").andExpect(jsonPath("$.code").value(code));
        new Browser().get("/api/certificates/" + code).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("王小明"))
                .andExpect(jsonPath("$.studentId").value("Z11****01"))
                .andExpect(jsonPath("$.event.id").value(event.getId()))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty());
        new Browser().get("/api/certificates/nope").andExpect(status().isNotFound());
        alice.get("/api/me/feedback").andExpect(jsonPath("$.length()").value(0));

        organizer.get(manage)
                .andExpect(jsonPath("$.responses").value(1))
                .andExpect(jsonPath("$.survey.locked").value(true))
                .andExpect(jsonPath("$.results[0].average").value(5.0))
                .andExpect(jsonPath("$.results[1].counts[0]").value(1));
        organizer.perform(put(manage, questions)).andExpect(status().isUnprocessableContent());

        String csv = new String(organizer.get(manage + ".csv").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("填答時間,1. 滿意度,2. 喜歡的部分", "王小明", "講者、點心", "李小華");
        alice.get(manage + ".csv").andExpect(status().isForbidden());

        organizer.post(manage + "/close", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.survey.closedAt").isNotEmpty());
        bob.get(form).andExpect(jsonPath("$.state").value("NOT_ELIGIBLE"));

        organizer.perform(MockMvcRequestBuilders.delete(manage)).andExpect(status().isNoContent());
        alice.get("/api/events/" + event.getId()).andExpect(jsonPath("$.feedback").isEmpty());
    }

    private static MockHttpServletRequestBuilder put(String path, String body) {
        return MockMvcRequestBuilders.put(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User userOf(String email) {
        return auth.findUser(users.findByEmail(email).orElseThrow().getId()).orElseThrow();
    }
}
