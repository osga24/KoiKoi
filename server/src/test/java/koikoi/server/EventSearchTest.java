package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

import koikoi.core.event.Event;
import koikoi.core.event.EventDetails;
import koikoi.core.exception.DeliveryException;
import koikoi.core.service.EventService;
import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.AdminRole;
import koikoi.core.user.Staff;
import koikoi.server.ai.TextModel;

/** 用一句話找活動：Ollama 換成假伺服器。沒有 Gemini 金鑰，所以也確認文字與圖片功能分開。 */
class EventSearchTest extends ApiTestSupport {
    static final BlockingQueue<String> requests = new LinkedBlockingQueue<>();
    static volatile int replyStatus;
    static volatile String replyContent;
    static volatile Duration replyDelay;
    static final HttpServer ollama = fakeOllama();

    @DynamicPropertySource
    static void ai(DynamicPropertyRegistry registry) {
        registry.add("koikoi.ai.ollama-url", () -> "http://127.0.0.1:" + ollama.getAddress().getPort() + "/");
        registry.add("koikoi.ai.searches-per-day", () -> 3);
    }

    @AfterAll
    static void stopOllama() {
        ollama.stop(0);
    }

    @Autowired
    UnitService units;
    @Autowired
    EventService events;
    @Autowired
    TextModel model;
    @Autowired
    Clock clock;
    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void resetReply() {
        // 活動的建立者要真的存在
        jdbc.sql("INSERT INTO users (id, email, name, identity, created_at)"
                + " VALUES ('search-admin', 'koikoi.searchadmin@yuntech.edu.tw', '管理員', 'STAFF', now())"
                + " ON CONFLICT DO NOTHING").update();
        replyStatus = 200;
        replyContent = "{\"ids\":[]}";
        replyDelay = Duration.ZERO;
        requests.clear();
    }

    @Test
    void topicIsMatchedByOllamaWithoutPrivateOrPersonalData() throws Exception {
        Unit club = club("搜尋吉他社");
        Event guitar = event(club, "指彈體驗", "提供練習用吉他\n名額有限", null);
        Event secret = event(club, "內部練團", "只給社員", "SECRET1");
        Browser student = login("z11397001@yuntech.edu.tw", "搜尋學生");

        replyContent = "{\"ids\":[\"" + guitar.getId() + "\",\"" + secret.getId() + "\",\"NOPE\"]}";
        search(student, "想學樂器")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(guitar.getId()));

        String body = requests.poll();
        assertThat(JsonPath.<String>read(body, "$.model")).isEqualTo("qwen3.5:9b");
        assertThat(JsonPath.<Boolean>read(body, "$.stream")).isFalse();
        assertThat(JsonPath.<Boolean>read(body, "$.think")).isFalse();
        assertThat(JsonPath.<List<String>>read(body, "$.format.properties.ids.items.enum"))
                .contains(guitar.getId()).doesNotContain(secret.getId());
        String prompt = JsonPath.read(body, "$.messages[0].content");
        assertThat(prompt).contains("想學樂器", "指彈體驗", "提供練習用吉他 名額有限", "搜尋吉他社")
                .doesNotContain("內部練團", "搜尋學生", "Z11397001");
    }

    @Test
    void visitorsCannotSearchAndCsrfIsRequired() throws Exception {
        Browser visitor = new Browser();
        visitor.get("/api/session");
        search(visitor, "想學樂器").andExpect(status().isUnauthorized());
        Browser student = login("z11397002@yuntech.edu.tw", "搜尋學生");
        student.cookies.remove("XSRF-TOKEN");
        search(student, "想學樂器").andExpect(status().isForbidden());
        assertThat(requests).isEmpty();
    }

    @Test
    void failuresAre503AndDailyLimitIs422() throws Exception {
        event(club("搜尋故障社"), "社課", "說明", null);
        Browser student = login("z11397003@yuntech.edu.tw", "搜尋學生");

        replyStatus = 500;
        search(student, "想學樂器").andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 服務暫時無法使用，請稍後再試"));
        replyStatus = 200;
        replyContent = "{\"ids\":[";
        search(student, "想學樂器").andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 沒有產生內容，請調整內容後再試"));
        replyContent = "{\"ids\":[]}";
        search(student, "想學樂器").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        search(student, "想學樂器").andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("今天的搜尋次數已達上限，明天再試"));
        assertThat(requests).hasSize(3);
    }

    @Test
    void slowModelIsGivenUp() {
        replyDelay = Duration.ofSeconds(2);
        assertThatThrownBy(() -> model.json("嗨", Map.of("type", "object"), Duration.ofMillis(200)))
                .isInstanceOf(DeliveryException.class);
    }

    @Test
    void draftsUseOllamaWhileImagesStayOff() throws Exception {
        Unit club = club("搜尋草稿社");
        units.addMember(admin(), club.getId(), "koikoi.search@yuntech.edu.tw");
        Browser organizer = login("koikoi.search@yuntech.edu.tw", "社長");
        String input = "{\"unitId\":\"" + club.getId() + "\",\"title\":\"\",\"description\":\"迎新\"}";

        organizer.get("/api/manage/ai").andExpect(jsonPath("$.text").value(true))
                .andExpect(jsonPath("$.image").value(false));
        replyContent = "{\"title\":\"迎新晚會\",\"description\":\"介紹\"}";
        organizer.post("/api/manage/ai/description", input).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("迎新晚會"));
        organizer.post("/api/manage/ai/image", input).andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 功能尚未啟用"));
    }

    private static ResultActions search(Browser who, String q) throws Exception {
        return who.post("/api/events/search", "{\"q\":\"" + q + "\"}");
    }

    private Unit club(String name) {
        return units.create(admin(), name, UnitType.CLUB, "", "#336699");
    }

    private Event event(Unit unit, String title, String description, String inviteCode) {
        LocalDateTime start = LocalDateTime.now(clock).plusDays(1);
        return events.create(admin(), unit.getId(), new EventDetails(title, description, "活動中心", start,
                start.plusHours(2), 5, null, null, null, null, null, inviteCode, null));
    }

    private Staff admin() {
        Staff admin = new Staff("search-admin", "koikoi.searchadmin@yuntech.edu.tw", "管理員", null, null);
        admin.replaceRoles(List.of(new AdminRole()));
        return admin;
    }

    private static HttpServer fakeOllama() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/chat", exchange -> {
                requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                try {
                    Thread.sleep(replyDelay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                byte[] out = "{\"message\":{\"role\":\"assistant\",\"content\":\"%s\"},\"done\":true}"
                        .formatted(replyContent.replace("\"", "\\\"")).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(replyStatus, out.length);
                exchange.getResponseBody().write(out);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
