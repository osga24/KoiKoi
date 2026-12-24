package koikoi.server.ai;

import koikoi.core.exception.DeliveryException;
import koikoi.server.ai.Images.Image;

/** 會畫圖的模型。用哪一個由設定決定：有 koikoi.ai.openai-api-key 用 {@link OpenAi}，否則用 {@link Gemini}。 */
public interface ImageModel {
    boolean enabled();

    /**
     * 正方形圖片，JPEG 或 PNG。
     *
     * @throws DeliveryException 逾時、無法使用或沒有產生內容；訊息可直接顯示
     */
    Image image(String prompt);
}
