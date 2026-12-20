package koikoi.server.ai;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import koikoi.core.exception.ValidationException;
import koikoi.server.config.KoikoiProperties;

/** 活動圖片（AI 產生或主辦者上傳）。存進活動前都只是草稿，只有新增的人能拿去用。 */
@Repository
public class Images {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private final JdbcClient jdbc;
    private final Clock clock;
    private final int perDay;

    public Images(JdbcClient jdbc, Clock clock, KoikoiProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.perDay = properties.ai().imagesPerDay();
    }

    public record Image(String contentType, byte[] content) {
    }

    /** 看檔頭認 JPEG 或 PNG，{@link #MAX_BYTES} 以內；其他都回傳 null。 */
    public static Image of(byte[] bytes) {
        String type = startsWith(bytes, JPEG) ? "image/jpeg" : startsWith(bytes, PNG) ? "image/png" : null;
        return type == null || bytes.length > MAX_BYTES ? null : new Image(type, bytes);
    }

    /** 每人 24 小時內新增的圖片（AI 產生和上傳合計）不超過 koikoi.ai.images-per-day 張。 */
    public void requireQuota(String userId) {
        // shortcut: 同時送出的請求可能多存幾張，要嚴格限制時改成鎖住使用者再數
        if (countSince(userId, OffsetDateTime.now(clock).minusDays(1)) >= perDay) {
            throw new ValidationException("今天新增圖片的次數已達上限，明天再試");
        }
    }

    /** 存成新圖片並回傳 id；順便刪掉超過一天、沒有活動用到的草稿。 */
    @Transactional
    public String save(String userId, Image image) {
        jdbc.sql("""
                DELETE FROM images WHERE created_at < now() - interval '1 day'
                    AND NOT EXISTS (SELECT 1 FROM events WHERE events.image_id = images.id)""")
                .update();
        String id = UUID.randomUUID().toString();
        jdbc.sql("""
                INSERT INTO images (id, created_by, created_at, content_type, content)
                VALUES (:id, :userId, now(), :contentType, :content)""")
                .param("id", id)
                .param("userId", userId)
                .param("contentType", image.contentType())
                .param("content", image.content())
                .update();
        return id;
    }

    private int countSince(String userId, OffsetDateTime since) {
        return jdbc.sql("SELECT count(*) FROM images WHERE created_by = :userId AND created_at > :since")
                .param("userId", userId)
                .param("since", since)
                .query(Integer.class)
                .single();
    }

    public boolean ownedBy(String imageId, String userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM images WHERE id = :id AND created_by = :userId)")
                .param("id", imageId)
                .param("userId", userId)
                .query(Boolean.class)
                .single();
    }

    public Optional<Image> find(String imageId) {
        return jdbc.sql("SELECT content_type, content FROM images WHERE id = :id")
                .param("id", imageId)
                .query(Image.class)
                .optional();
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        return bytes.length >= prefix.length && Arrays.equals(bytes, 0, prefix.length, prefix, 0, prefix.length);
    }
}
