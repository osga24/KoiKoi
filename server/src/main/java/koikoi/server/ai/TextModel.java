package koikoi.server.ai;

import java.time.Duration;
import java.util.Map;

import koikoi.core.exception.DeliveryException;
import tools.jackson.databind.JsonNode;

/** 會寫文字的模型。用哪一個由設定決定：有 koikoi.ai.ollama-url 用 {@link Ollama}，否則用 {@link Gemini}；OpenAI 只負責圖片。 */
public interface TextModel {
    boolean enabled();

    /**
     * 依 JSON schema 產生一個 JSON 物件。
     *
     * @param timeout 含重試最多等多久
     * @throws DeliveryException 逾時、無法使用或沒有產生內容；訊息可直接顯示
     */
    JsonNode json(String prompt, Map<String, Object> schema, Duration timeout);

    static DeliveryException unavailable(Exception cause) {
        return new DeliveryException("AI 服務暫時無法使用，請稍後再試", cause);
    }

    static DeliveryException noResult() {
        return new DeliveryException("AI 沒有產生內容，請調整內容後再試", null);
    }
}
