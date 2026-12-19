package koikoi.core.checkin;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import koikoi.core.exception.InvalidTicketException;

/**
 * 每 15 秒更換的報到碼：{@code KOI1.{ticketId}.{step}.{mac}}，
 * mac 為伺服器金鑰對 {@code ticketId.step} 的 HMAC-SHA256 前 16 bytes。
 */
public class RollingCode {
    public static final int STEP_SECONDS = 15;
    private static final String PREFIX = "KOI1";
    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public RollingCode(byte[] key) {
        this.key = new SecretKeySpec(key.clone(), ALGORITHM);
    }

    /**
     * 每次啟動產生新金鑰。shortcut: 重啟後 30 秒內出示的碼會失效，多台主機時改從環境變數讀取。
     */
    public static RollingCode withRandomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return new RollingCode(bytes);
    }

    /** 以伺服器時間計算目前時段。 */
    public static long stepAt(Instant now) {
        return Math.floorDiv(now.getEpochSecond(), STEP_SECONDS);
    }

    /** 距離下一個時段的秒數，給前端排程更新。 */
    public static int secondsUntilNextStep(Instant now) {
        return STEP_SECONDS - (int) Math.floorMod(now.getEpochSecond(), STEP_SECONDS);
    }

    public String codeFor(Ticket ticket, long step) {
        return String.join(".", PREFIX, ticket.getTicketId(), Long.toString(step), mac(ticket.getTicketId(), step));
    }

    /** 驗證碼正確，且是目前或前一個時段（一個碼最多 30 秒內有效）。 */
    public boolean verify(Ticket ticket, long step, String mac, Instant now) {
        long current = stepAt(now);
        if (step != current && step != current - 1) {
            return false;
        }
        return MessageDigest.isEqual(mac(ticket.getTicketId(), step).getBytes(StandardCharsets.UTF_8), mac.getBytes(StandardCharsets.UTF_8));
    }

    /** 解析 QR code 內容；格式不符時丟出 {@link InvalidTicketException}。 */
    public static Payload parse(String code) {
        String[] parts = code == null ? new String[0] : code.strip().split("\\.");
        if (parts.length != 4 || !PREFIX.equals(parts[0])) {
            throw new InvalidTicketException();
        }
        try {
            return new Payload(parts[1], Long.parseLong(parts[2]), parts[3]);
        } catch (NumberFormatException e) {
            throw new InvalidTicketException();
        }
    }

    private String mac(String ticketId, long step) {
        try {
            Mac hmac = Mac.getInstance(ALGORITHM);
            hmac.init(key);
            byte[] full = hmac.doFinal((ticketId + "." + step).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(full, 16));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** QR code 拆解後的內容。 */
    public record Payload(String ticketId, long step, String mac) {
    }
}
