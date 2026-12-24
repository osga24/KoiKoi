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
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import koikoi.core.exception.DeliveryException;
import koikoi.server.ai.Images.Image;
import koikoi.server.config.KoikoiProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/** OpenAI Images API（{@code POST /images/generations}），只用來產生圖片。金鑰只放在標頭，不寫進網址或 log。 */
@Component
@Primary
@ConditionalOnExpression("!'${koikoi.ai.openai-api-key:}'.isBlank()")
public class OpenAi implements ImageModel, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(OpenAi.class);

    private final URI generations;
    private final String apiKey;
    private final String model;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public OpenAi(KoikoiProperties properties, JsonMapper json) {
        KoikoiProperties.Ai ai = properties.ai();
        this.generations = URI.create(ai.openaiBaseUrl() + "/images/generations");
        this.apiKey = ai.openaiApiKey().strip();
        this.model = ai.openaiImageModel();
        this.json = json;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Image image(String prompt) {
        // quality low：最便宜的一級，活動圖示夠用
        byte[] body = json.writeValueAsBytes(Map.of("model", model, "prompt", prompt, "n", 1,
                "size", "1024x1024", "quality", "low", "output_format", "jpeg"));
        HttpRequest request = HttpRequest.newBuilder(generations)
                .timeout(Duration.ofSeconds(90))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<byte[]> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("OpenAI 連線失敗：{}", e.getClass().getSimpleName());
            throw TextModel.unavailable(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw TextModel.unavailable(e);
        }
        JsonNode root = parse(response.body());
        JsonNode error = root.path("error");
        if (response.statusCode() == 429) {
            log.warn("OpenAI 額度用完：{}", truncate(error.path("message").asString("")));
            throw new DeliveryException("AI 使用量已達上限，請稍後再試", null);
        }
        if ("moderation_blocked".equals(error.path("code").asString(""))) {
            throw TextModel.noResult();
        }
        if (response.statusCode() / 100 != 2) {
            log.warn("OpenAI 回應 {}：{}", response.statusCode(), truncate(error.path("message").asString("")));
            throw TextModel.unavailable(null);
        }
        Image image;
        try {
            image = Images.of(Base64.getDecoder().decode(root.path("data").path(0).path("b64_json").asString("")));
        } catch (IllegalArgumentException e) {
            image = null;
        }
        if (image == null) {
            throw TextModel.noResult();
        }
        return image;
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
