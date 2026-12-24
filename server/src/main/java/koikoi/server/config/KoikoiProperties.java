package koikoi.server.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 初始管理員名單（koikoi.admin-emails）由 {@link koikoi.server.persistence.JdbcMemberRepository} 讀取。
 *
 * @param schoolDomain 只接受此網域的信箱登入
 * @param mailFrom     寄件者；空白時使用 SMTP 帳號
 */
@ConfigurationProperties("koikoi")
public record KoikoiProperties(String schoolDomain, String mailFrom, Push push, Ai ai) {
    /**
     * @param publicKey  VAPID 公鑰（base64url，未壓縮的 65 bytes）；與私鑰任一空白時用暫時金鑰
     * @param privateKey VAPID 私鑰（base64url，32 bytes）
     * @param subject    推播服務聯絡用的 mailto: 或 https: 網址
     * @param hosts      允許的推播服務主機；訂閱網址的主機名要相同，或以「.主機」結尾
     */
    public record Push(String publicKey, String privateKey, String subject, List<String> hosts) {
    }

    /**
     * @param apiKey       Gemini API 金鑰；沒設定 ollamaUrl 時寫文字，沒設定 openaiApiKey 時產生圖片
     * @param baseUrl      Gemini API 網址，測試時換成假伺服器
     * @param textModel    寫活動介紹的模型
     * @param imageModel   Gemini 產生活動圖片的模型
     * @param imagesPerDay 每人 24 小時內最多產生幾張圖片
     * @param ollamaUrl    自架 Ollama 的網址；有填時文字功能改用它
     * @param ollamaModel  Ollama 的模型名稱
     * @param searchesPerDay 每人每天最多用 AI 找幾次活動
     * @param openaiApiKey OpenAI API 金鑰；有填時產生圖片改用它（不寫文字）
     * @param openaiBaseUrl OpenAI API 網址，測試時換成假伺服器
     * @param openaiImageModel OpenAI 產生活動圖片的模型
     */
    public record Ai(String apiKey, String baseUrl, String textModel, String imageModel, int imagesPerDay,
            String ollamaUrl, String ollamaModel, int searchesPerDay, String openaiApiKey, String openaiBaseUrl,
            String openaiImageModel) {
    }
}
