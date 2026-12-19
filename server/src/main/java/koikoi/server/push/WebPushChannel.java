package koikoi.server.push;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.interaso.webpush.WebPush;

import koikoi.core.notify.Notification;
import koikoi.core.notify.NotificationChannel;
import koikoi.core.user.User;
import koikoi.server.push.PushSubscriptions.Subscription;
import tools.jackson.databind.json.JsonMapper;

/**
 * Web Push（NTF-01）：整批丟到 virtual thread 逐一送出，呼叫端不等待；失敗只記 log。
 * endpoint 本身就是憑證，log 只記主機與狀態碼。
 */
public class WebPushChannel implements NotificationChannel, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(WebPushChannel.class);
    private static final int TTL_SECONDS = 86400;
    private static final Base64.Decoder BASE64URL = Base64.getUrlDecoder();

    private final WebPush webPush;
    private final PushSubscriptions subscriptions;
    private final JsonMapper json;
    // 自己持有而不註冊成 bean：有 Executor bean 時 Spring Boot 就不建立 applicationTaskExecutor
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    // 不跟隨轉址：推播服務不會轉址，跟了等於繞過主機白名單
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public WebPushChannel(WebPush webPush, PushSubscriptions subscriptions, JsonMapper json) {
        this.webPush = webPush;
        this.subscriptions = subscriptions;
        this.json = json;
    }

    @Override
    public void send(List<? extends User> recipients, Notification notification) {
        List<String> userIds = recipients.stream().map(User::getId).toList();
        try {
            executor.execute(() -> deliver(userIds, notification));
        } catch (RejectedExecutionException e) {
            log.warn("推播未送出：伺服器正在關閉");
        }
    }

    private void deliver(List<String> userIds, Notification notification) {
        try {
            byte[] payload = json.writeValueAsBytes(notification);
            // 每筆各一條 virtual thread：一個慢的推播服務不會拖住其他人
            for (Subscription s : subscriptions.findByUsers(userIds)) {
                executor.execute(() -> post(s, payload));
            }
        } catch (Exception e) {
            log.warn("推播失敗", e);
        }
    }

    private void post(Subscription s, byte[] payload) {
        String host = URI.create(s.endpoint()).getHost();
        try {
            byte[] body = webPush.getBody(payload, BASE64URL.decode(s.p256dh()), BASE64URL.decode(s.auth()));
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(s.endpoint()))
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            webPush.getHeaders(s.endpoint(), TTL_SECONDS, null, null).forEach(request::header);
            int status = http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 404 || status == 410) {
                subscriptions.delete(s.endpoint());
            } else if (status / 100 != 2) {
                log.warn("推播服務 {} 回應 {}", host, status);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Kotlin 的函式庫可能丟出未宣告的 checked exception，所以接 Exception
            log.warn("推播到 {} 失敗：{}", host, e.getClass().getSimpleName());
        }
    }

    @Override
    public void close() {
        executor.close();
        http.close();
    }
}
