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
public record KoikoiProperties(String schoolDomain, String mailFrom, Push push) {
    /**
     * @param publicKey  VAPID 公鑰（base64url，未壓縮的 65 bytes）；與私鑰任一空白時用暫時金鑰
     * @param privateKey VAPID 私鑰（base64url，32 bytes）
     * @param subject    推播服務聯絡用的 mailto: 或 https: 網址
     * @param hosts      允許的推播服務主機；訂閱網址的主機名要相同，或以「.主機」結尾
     */
    public record Push(String publicKey, String privateKey, String subject, List<String> hosts) {
    }
}
