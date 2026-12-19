package koikoi.server.api;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.interaso.webpush.WebPush;

import koikoi.core.exception.ValidationException;
import koikoi.core.user.User;
import koikoi.server.config.KoikoiProperties;
import koikoi.server.push.PushSubscriptions;
import koikoi.server.push.PushSubscriptions.Subscription;

/** 推播訂閱（NTF-01）。伺服器之後會 POST 到使用者給的 endpoint，所以只接受允許清單裡的推播服務（防 SSRF）。 */
@RestController
@RequestMapping("/api/push-subscriptions")
public class PushApi {
    private final WebPush webPush;
    private final PushSubscriptions subscriptions;
    private final List<String> hosts;

    public PushApi(WebPush webPush, PushSubscriptions subscriptions, KoikoiProperties properties) {
        this.webPush = webPush;
        this.subscriptions = subscriptions;
        this.hosts = properties.push().hosts();
    }

    @GetMapping("/key")
    public Key key() {
        return new Key(Base64.getUrlEncoder().withoutPadding()
                .encodeToString(webPush.getVapidKeys().getApplicationServerKey()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(User me, @RequestBody SubscriptionInput in) {
        if (in.keys() == null || bytes(in.keys().p256dh(), 65)[0] != 4) {
            throw new ValidationException("推播金鑰格式不正確");
        }
        bytes(in.keys().auth(), 16);
        subscriptions.save(me.getId(), new Subscription(allowed(in.endpoint()), in.keys().p256dh(), in.keys().auth()));
    }

    private String allowed(String endpoint) {
        try {
            URI uri = new URI(endpoint);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            if (endpoint.length() <= 1024 && "https".equals(uri.getScheme()) && uri.getRawUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && hosts.stream().anyMatch(h -> host.equals(h) || host.endsWith("." + h))) {
                return endpoint;
            }
        } catch (URISyntaxException | NullPointerException e) {
            // 落到下面的錯誤
        }
        throw new ValidationException("不支援的推播服務");
    }

    private static byte[] bytes(String base64url, int length) {
        try {
            byte[] b = Base64.getUrlDecoder().decode(base64url);
            if (b.length == length) {
                return b;
            }
        } catch (IllegalArgumentException | NullPointerException e) {
            // 落到下面的錯誤
        }
        throw new ValidationException("推播金鑰格式不正確");
    }

    public record Key(String publicKey) {
    }

    /** 瀏覽器 {@code PushSubscription.toJSON()} 的格式；{@code expirationTime} 用不到。 */
    public record SubscriptionInput(String endpoint, Keys keys) {
        public record Keys(String p256dh, String auth) {
        }
    }
}
