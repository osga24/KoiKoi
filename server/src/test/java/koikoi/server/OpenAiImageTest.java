package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.AdminRole;
import koikoi.core.user.Staff;

/** Gemini 和 OpenAI 都有設定時：Gemini 寫文字、OpenAI 產生圖片。兩家都換成同一個假伺服器。 */
class OpenAiImageTest extends ApiTestSupport {
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3};
    private static final String TEXT_REPLY = """
            {"status":"completed","steps":[{"type":"model_output","content":[{"type":"text",
             "text":"{\\"title\\":\\"\\",\\"description\\":\\"介紹\\"}"}]}]}""";

    record Request(String path, String authorization, String body) {
    }

    static final BlockingQueue<Request> requests = new LinkedBlockingQueue<>();
    static volatile int replyStatus = 200;
    static volatile String imageReply = """
            {"data":[{"b64_json":"%s"}]}""".formatted(Base64.getEncoder().encodeToString(JPEG));
    static final HttpServer server = fakeServer();

    @DynamicPropertySource
    static void ai(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        registry.add("koikoi.ai.api-key", () -> "gemini-key");
        registry.add("koikoi.ai.base-url", () -> base + "/v1beta");
        registry.add("koikoi.ai.openai-api-key", () -> "openai-key");
        registry.add("koikoi.ai.openai-base-url", () -> base + "/v1");
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Autowired
    UnitService units;

    @Test
    void geminiWritesTextAndOpenAiDrawsImages() throws Exception {
        Staff admin = new Staff("openai-admin", "koikoi.openaiadmin@yuntech.edu.tw", "管理員", null, null);
        admin.replaceRoles(List.of(new AdminRole()));
        Unit club = units.create(admin, "OpenAI 圖片社", UnitType.CLUB, "", "#336699");
        units.addMember(admin, club.getId(), "koikoi.openai1@yuntech.edu.tw");
        Browser organizer = login("koikoi.openai1@yuntech.edu.tw", "社長");
        String input = "{\"unitId\":\"%s\",\"title\":\"吉他社課\",\"description\":\"帶吉他\"}".formatted(club.getId());

        organizer.get("/api/manage/ai").andExpect(jsonPath("$.text").value(true))
                .andExpect(jsonPath("$.image").value(true));

        String imageId = json(organizer.post("/api/manage/ai/image", input).andExpect(status().isOk()), "$.imageId");
        Request r = requests.poll();
        assertThat(r.path()).isEqualTo("/v1/images/generations");
        assertThat(r.authorization()).isEqualTo("Bearer openai-key");
        // 最便宜的設定：低畫質、1024 正方形
        assertThat(JsonPath.<Map<String, Object>>read(r.body(), "$")).containsEntry("model", "gpt-image-2.5-flare")
                .containsEntry("quality", "low").containsEntry("size", "1024x1024")
                .containsEntry("output_format", "jpeg").doesNotContainKey("response_format");
        assertThat(JsonPath.<String>read(r.body(), "$.prompt")).contains("吉他社課");
        mvc.perform(get("/api/images/" + imageId)).andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(JPEG));

        organizer.post("/api/manage/ai/description", input).andExpect(status().isOk());
        assertThat(requests).extracting(Request::path).containsOnly("/v1beta/interactions").hasSize(2);
        requests.clear();

        replyStatus = 400;
        imageReply = "{\"error\":{\"code\":\"moderation_blocked\",\"message\":\"rejected\"}}";
        organizer.post("/api/manage/ai/image", input).andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 沒有產生內容，請調整內容後再試"));
        replyStatus = 500;
        imageReply = "{\"error\":{\"code\":\"server_error\",\"message\":\"模擬故障\"}}";
        organizer.post("/api/manage/ai/image", input).andExpect(status().is(503))
                .andExpect(jsonPath("$.detail").value("AI 服務暫時無法使用，請稍後再試"));
    }

    private static HttpServer fakeServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                requests.add(new Request(path, exchange.getRequestHeaders().getFirst("Authorization"), body));
                boolean image = path.endsWith("/images/generations");
                byte[] out = (image ? imageReply : TEXT_REPLY).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(image ? replyStatus : 200, out.length);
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
