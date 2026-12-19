package koikoi.server.push;

import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 推播訂閱；一台裝置（endpoint）只屬於最後登記它的使用者。 */
@Repository
public class PushSubscriptions {
    /** 每位使用者只留最新幾筆，擋掉灌一堆 endpoint 的人。 */
    static final int PER_USER = 5;

    private final JdbcClient jdbc;

    public PushSubscriptions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Subscription(String endpoint, String p256dh, String auth) {
    }

    @Transactional
    public void save(String userId, Subscription s) {
        jdbc.sql("""
                INSERT INTO push_subscriptions (endpoint, user_id, p256dh, auth, created_at)
                VALUES (:endpoint, :userId, :p256dh, :auth, now())
                ON CONFLICT (endpoint) DO UPDATE SET user_id = excluded.user_id, p256dh = excluded.p256dh,
                    auth = excluded.auth, created_at = excluded.created_at""")
                .param("endpoint", s.endpoint())
                .param("userId", userId)
                .param("p256dh", s.p256dh())
                .param("auth", s.auth())
                .update();
        jdbc.sql("""
                DELETE FROM push_subscriptions WHERE user_id = :userId AND endpoint NOT IN (
                    SELECT endpoint FROM push_subscriptions WHERE user_id = :userId
                    ORDER BY created_at DESC, endpoint LIMIT :keep)""")
                .param("userId", userId)
                .param("keep", PER_USER)
                .update();
    }

    public List<Subscription> findByUsers(Collection<String> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT endpoint, p256dh, auth FROM push_subscriptions WHERE user_id IN (:ids)")
                .param("ids", userIds)
                .query(Subscription.class)
                .list();
    }

    public void delete(String endpoint) {
        jdbc.sql("DELETE FROM push_subscriptions WHERE endpoint = :endpoint").param("endpoint", endpoint).update();
    }
}
