package koikoi.core.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import koikoi.core.exception.InvalidOtpException;
import koikoi.core.exception.OtpRateLimitException;

/**
 * 登入驗證碼。只存在記憶體、只存雜湊值。
 * shortcut: 已驗證的信箱不會從記憶體移除（保留寄送紀錄做頻率限制），使用者數量以學校規模為上限。
 */
public class OtpStore {
    static final Duration TTL = Duration.ofMinutes(5);
    static final Duration COOLDOWN = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;
    static final int HOURLY_LIMIT = 5;
    /** 去掉容易看錯的 0/O、1/I/L，31^6 約 8.9 億種組合。 */
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Entry> entries = new HashMap<>();

    public OtpStore(Clock clock) {
        this.clock = clock;
    }

    /** 產生新的 6 碼英數驗證碼，舊碼立即失效。超過寄送頻率時丟出 {@link OtpRateLimitException}。 */
    public synchronized String issue(String email) {
        Instant now = clock.instant();
        Entry entry = entries.computeIfAbsent(email, k -> new Entry());
        entry.sent.removeIf(t -> !t.isAfter(now.minus(Duration.ofHours(1))));
        if (!entry.sent.isEmpty() && entry.sent.peekLast().isAfter(now.minus(COOLDOWN))) {
            long wait = Duration.between(now, entry.sent.peekLast().plus(COOLDOWN)).toSeconds() + 1;
            throw new OtpRateLimitException("請在 " + wait + " 秒後重新寄送");
        }
        if (entry.sent.size() >= HOURLY_LIMIT) {
            throw new OtpRateLimitException("寄送次數過多，請一小時後再試");
        }
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        String code = sb.toString();
        entry.hash = hash(email, code);
        entry.expiresAt = now.plus(TTL);
        entry.attempts = 0;
        entry.sent.addLast(now);
        return code;
    }

    /** 不分大小寫。驗證成功後驗證碼即失效；錯誤 5 次後也失效。 */
    public synchronized void verify(String email, String code) {
        Entry entry = entries.get(email);
        if (entry == null || entry.hash == null || !clock.instant().isBefore(entry.expiresAt)) {
            throw new InvalidOtpException();
        }
        if (code == null || !MessageDigest.isEqual(entry.hash, hash(email, code.strip().toUpperCase(Locale.ROOT)))) {
            if (++entry.attempts >= MAX_ATTEMPTS) {
                entry.hash = null;
                throw new InvalidOtpException("錯誤次數過多，請重新寄送驗證碼");
            }
            throw new InvalidOtpException();
        }
        entry.hash = null;
    }

    private static byte[] hash(String email, String code) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest((email + ":" + code).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Entry {
        private byte[] hash;
        private Instant expiresAt;
        private int attempts;
        private final Deque<Instant> sent = new ArrayDeque<>();
    }
}
