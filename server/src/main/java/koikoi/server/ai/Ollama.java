package koikoi.server.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import koikoi.server.config.KoikoiProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 自架的 Ollama（{@code POST /api/chat}）。失敗時不會改用 Gemini，以免在不知情時把資料送到外部。 */
@Component
@Primary
@ConditionalOnExpression("!'${koikoi.ai.ollama-url:}'.isBlank()")
public class Ollama implements TextModel, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(Ollama.class);
    /** 活動介紹最多 1500 字，留一點餘裕；避免模型停不下來一直占著顯卡。 */
    private static final int MAX_TOKENS = 3000;

    private final URI chat;
    private final String model;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public Ollama(KoikoiProperties properties, JsonMapper json) {
        this.chat = URI.create(properties.ai().ollamaUrl().strip().replaceAll("/+$", "") + "/api/chat");
        this.model = properties.ai().ollamaModel();
        this.json = json;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public JsonNode json(String prompt, Map<String, Object> schema, Duration timeout) {
        // think: false：思考過程會多花好幾倍時間；不送 num_ctx，改了會讓 Ollama 重新載入模型
        byte[] body = json.writeValueAsBytes(Map.of(
                "model", model,
                "messages", List.of(Map.of("role", "user", "content", prompt)),
                "stream", false,
                "think", false,
                "format", schema,
                "options", Map.of("temperature", 0, "num_predict", MAX_TOKENS)));
        HttpRequest request = HttpRequest.newBuilder(chat)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<byte[]> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("Ollama 連線失敗：{}", e.getClass().getSimpleName());
            throw TextModel.unavailable(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw TextModel.unavailable(e);
        }
        if (response.statusCode() != 200) {
            log.warn("Ollama 回應 {}", response.statusCode());
            throw TextModel.unavailable(null);
        }
        try {
            JsonNode result = json.readTree(json.readTree(response.body()).path("message").path("content").asString(""));
            if (result.isObject()) {
                return result;
            }
        } catch (JacksonException e) {
            log.warn("Ollama 回傳的不是 JSON");
        }
        throw TextModel.noResult();
    }

    @Override
    public void close() {
        http.close();
    }
}
