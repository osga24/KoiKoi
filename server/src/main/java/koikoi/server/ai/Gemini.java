package koikoi.server.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import koikoi.core.exception.DeliveryException;
import koikoi.server.ai.Images.Image;
import koikoi.server.config.KoikoiProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * Gemini Interactions API（{@code POST /interactions}）。不存對話（store: false）。
 * 金鑰只放在標頭，不寫進網址或 log。
 */
@Component
public class Gemini implements TextModel, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(Gemini.class);
    private static final String API_REVISION = "2026-05-20";
    private static final Duration RETRY_DELAY = Duration.ofSeconds(1);

    private final KoikoiProperties.Ai ai;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public Gemini(KoikoiProperties properties, JsonMapper json) {
        this.ai = properties.ai();
        this.json = json;
    }

    @Override
    public boolean enabled() {
        return !ai.apiKey().isBlank();
    }

    @Override
    public JsonNode json(String prompt, Map<String, Object> schema, Duration timeout) {
        JsonNode block = output(ai.textModel(), prompt,
                Map.of("type", "text", "mime_type", "application/json", "schema", schema), "text", timeout);
        try {
            return json.readTree(block.path("text").asString(""));
        } catch (JacksonException e) {
            throw TextModel.noResult();
        }
    }

    /** 正方形圖片；只收 JPEG 或 PNG。 */
    public Image image(String prompt) {
        JsonNode block = output(ai.imageModel(), prompt, Map.of("type", "image", "mime_type", "image/jpeg",
                "aspect_ratio", "1:1", "image_size", "1K"), "image", Duration.ofSeconds(90));
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(block.path("data").asString(""));
        } catch (IllegalArgumentException e) {
            throw TextModel.noResult();
        }
        Image image = Images.of(bytes);
        if (image == null) {
            throw TextModel.noResult();
        }
        return image;
    }

    /** 送出請求，回傳第一個 {@code type} 相符的輸出區塊；{@code timeout} 含重試。 */
    private JsonNode output(String model, String prompt, Map<String, Object> format, String type, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        // 不送 temperature 等取樣參數：目前的模型會拒絕
        byte[] body = json.writeValueAsBytes(
                Map.of("model", model, "input", prompt, "store", false, "response_format", format));
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(ai.baseUrl() + "/interactions"))
                .header("x-goog-api-key", ai.apiKey())
                .header("Content-Type", "application/json")
                .header("Api-Revision", API_REVISION)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        HttpResponse<byte[]> response;
        JsonNode root;
        // 503 是模型一時太忙（high demand），通常隔一兩秒就好，最多再試兩次
        for (int attempt = 1;; attempt++) {
            Duration left = Duration.ofNanos(deadline - System.nanoTime());
            if (!left.isPositive()) {
                throw TextModel.unavailable(null);
            }
            try {
                response = http.send(request.timeout(left).build(), HttpResponse.BodyHandlers.ofByteArray());
            } catch (IOException e) {
                log.warn("Gemini 連線失敗：{}", e.getClass().getSimpleName());
                throw TextModel.unavailable(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw TextModel.unavailable(e);
            }
            root = parse(response.body());
            if (response.statusCode() != 503 || attempt == 3) {
                break;
            }
            log.info("Gemini 忙碌，第 {} 次重試", attempt);
            try {
                Thread.sleep(RETRY_DELAY.multipliedBy(attempt));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw TextModel.unavailable(e);
            }
        }
        if (response.statusCode() == 429) {
            log.warn("Gemini 額度用完：{}", truncate(root.path("error").path("message").asString("")));
            throw new DeliveryException("AI 使用量已達上限，請稍後再試", null);
        }
        if (response.statusCode() / 100 != 2) {
            log.warn("Gemini 回應 {}：{}", response.statusCode(),
                    truncate(root.path("error").path("message").asString("")));
            throw TextModel.unavailable(null);
        }
        // 安全性拒答的格式沒有文件，所以沒拿到預期的區塊都當成沒有結果
        if ("completed".equals(root.path("status").asString(""))) {
            for (JsonNode step : root.path("steps")) {
                if ("model_output".equals(step.path("type").asString(""))) {
                    for (JsonNode content : step.path("content")) {
                        if (type.equals(content.path("type").asString(""))) {
                            return content;
                        }
                    }
                }
            }
        }
        log.warn("Gemini 沒有產生 {}：status={} errors={}", type, root.path("status").asString(""),
                truncate(root.path("errors").toString()));
        throw TextModel.noResult();
    }

    private JsonNode parse(byte[] body) {
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            return MissingNode.getInstance();
        }
    }

    private static String truncate(String s) {
        return s.length() <= 200 ? s : s.substring(0, 200) + "…";
    }

    @Override
    public void close() {
        http.close();
    }
}
