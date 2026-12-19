package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.InetSocketAddress;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

import koikoi.core.repository.UserRepository;
import koikoi.core.service.UnitService;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitType;
import koikoi.core.user.AdminRole;
import koikoi.core.user.Staff;

/** 推播訂閱 API（NTF-01）與活動變更後真的送出 Web Push（NTF-04）。 */
class PushTest extends ApiTestSupport {
    private static final String KEY = "/api/push-subscriptions/key";
    private static final String SUBSCRIPTIONS = "/api/push-subscriptions";
    private static final String APPLE = "https://web.push.apple.com/";
    private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();

    @Autowired
    JdbcClient jdbc;
    @Autowired
    UserRepository users;
    @Autowired
    UnitService units;
    @Autowired
    Clock clock;

    final String p256dh = p256dh();
    final String auth = randomBase64url(16);

    @Test
    void endpointsNeedLogin() throws Exception {
        Browser b = new Browser();
        b.get("/api/session");
        b.get(KEY).andExpect(status().isUnauthorized());
        b.post(SUBSCRIPTIONS, subscription(APPLE + "anonymous", p256dh, auth)).andExpect(status().isUnauthorized());
    }

    @Test
    void keyIsUncompressedP256Point() throws Exception {
        Browser b = login("z11397001@yuntech.edu.tw", "推播甲");
        String key = json(b.get(KEY).andExpect(status().isOk()), "$.publicKey");

        assertThat(key).matches("[A-Za-z0-9_-]+");
        byte[] point = Base64.getUrlDecoder().decode(key);
        assertThat(point).hasSize(65);
        assertThat(point[0]).isEqualTo((byte) 4);
    }

    @Test
    void subscribeAcceptsOnlyKnownPushServicesAndWellFormedKeys() throws Exception {
        String email = "z11397002@yuntech.edu.tw";
        Browser b = login(email, "推播乙");

        b.post(SUBSCRIPTIONS, subscription(APPLE + "ok", p256dh, auth)).andExpect(status().isNoContent());
        b.post(SUBSCRIPTIONS, subscription("https://web.push.apple.com:443/port", p256dh, auth))
                .andExpect(status().isNoContent());
        assertThat(owner(APPLE + "ok")).contains(userId(email));

        byte[] compressed = Base64.getUrlDecoder().decode(p256dh);
        compressed[0] = 2;
        List<String> rejected = List.of(
                subscription("http://web.push.apple.com/x", p256dh, auth),
                subscription("https://evil.com/x", p256dh, auth),
                subscription("https://web.push.apple.com.evil.com/x", p256dh, auth),
                subscription("https://web.push.apple.com@evil.com/x", p256dh, auth),
                subscription("https://user@web.push.apple.com/x", p256dh, auth),
                subscription("https://web.push.apple.com:8443/x", p256dh, auth),
                subscription(APPLE + "a".repeat(1000), p256dh, auth),
                subscription(APPLE + "x", randomBase64url(64), auth),
                subscription(APPLE + "x", BASE64URL.encodeToString(compressed), auth),
                subscription(APPLE + "x", "不是 base64", auth),
                subscription(APPLE + "x", p256dh, randomBase64url(15)),
                subscription(APPLE + "x", p256dh, randomBase64url(17)),
                "{\"endpoint\":\"" + APPLE + "x\"}");
        for (String body : rejected) {
            b.post(SUBSCRIPTIONS, body)
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("ValidationException"));
        }
        assertThat(endpointsOf(userId(email)))
                .containsExactlyInAnyOrder(APPLE + "ok", "https://web.push.apple.com:443/port");
    }

    @Test
    void sameEndpointMovesToTheLatestUser() throws Exception {
        Browser first = login("z11397003@yuntech.edu.tw", "推播丙");
        Browser second = login("z11397004@yuntech.edu.tw", "推播丁");

        first.post(SUBSCRIPTIONS, subscription(APPLE + "shared", p256dh, auth)).andExpect(status().isNoContent());
        second.post(SUBSCRIPTIONS, subscription(APPLE + "shared", p256dh(), auth)).andExpect(status().isNoContent());

        assertThat(owner(APPLE + "shared")).contains(userId("z11397004@yuntech.edu.tw"));
        assertThat(endpointsOf(userId("z11397003@yuntech.edu.tw"))).isEmpty();
    }

    @Test
    void sixthSubscriptionDropsTheOldest() throws Exception {
        String email = "z11397005@yuntech.edu.tw";
        Browser b = login(email, "推播戊");

        for (int i = 1; i <= 6; i++) {
            b.post(SUBSCRIPTIONS, subscription(APPLE + "device" + i, p256dh, auth)).andExpect(status().isNoContent());
        }

        assertThat(endpointsOf(userId(email))).containsExactlyInAnyOrder(
                APPLE + "device2", APPLE + "device3", APPLE + "device4", APPLE + "device5", APPLE + "device6");
    }

    @Test
    void eventChangesArePushedToRegisteredStudents() throws Exception {
        Staff admin = new Staff("push-admin", "koikoi.pushadmin@yuntech.edu.tw", "管理員", null, null);
        admin.replaceRoles(List.of(new AdminRole()));
        Unit club = units.create(admin, "推播測試社", UnitType.CLUB, "", "#336699");
        units.addMember(admin, club.getId(), "koikoi.push@yuntech.edu.tw");
        Browser organizer = login("koikoi.push@yuntech.edu.tw", "社長");
        LocalDateTime start = LocalDateTime.now(clock).plusDays(1).truncatedTo(ChronoUnit.MINUTES);
        String eventId = json(organizer.post("/api/manage/events", event(club.getId(), "", "活動中心", start))
                .andExpect(status().isOk()), "$.id");

        String email = "z11397006@yuntech.edu.tw";
        Browser student = login(email, "推播己");
        student.post("/api/events/" + eventId + "/registration", "").andExpect(status().isOk());
        String publicKey = json(student.get(KEY), "$.publicKey");

        BlockingQueue<Headers> pushes = new LinkedBlockingQueue<>();
        AtomicInteger reply = new AtomicInteger(201);
        HttpServer pushService = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        pushService.createContext("/", exchange -> {
            if (exchange.getRequestMethod().equals("POST") && exchange.getRequestBody().readAllBytes().length > 0) {
                pushes.add(exchange.getRequestHeaders());
            }
            exchange.sendResponseHeaders(reply.get(), -1);
            exchange.close();
        });
        pushService.start();
        try {
            String endpoint = "http://127.0.0.1:" + pushService.getAddress().getPort() + "/push/student";
            jdbc.sql("INSERT INTO push_subscriptions (endpoint, user_id, p256dh, auth, created_at) "
                    + "VALUES (?, ?, ?, ?, now())").params(endpoint, userId(email), p256dh, auth).update();

            edit(organizer, eventId, event(club.getId(), "", "活動中心", start.plusHours(1)));
            Headers push = pushes.poll(10, TimeUnit.SECONDS);
            assertThat(push).isNotNull();
            assertThat(push.getFirst("Content-Encoding")).isEqualTo("aes128gcm");
            assertThat(push.getFirst("Authorization")).startsWith("vapid ").contains("k=" + publicKey);
            assertThat(push.getFirst("TTL")).isNotBlank();

            edit(organizer, eventId, event(club.getId(), "只改說明", "活動中心", start.plusHours(1)));
            assertThat(pushes.poll(2, TimeUnit.SECONDS)).isNull();

            reply.set(410);
            edit(organizer, eventId, event(club.getId(), "只改說明", "圖書館", start.plusHours(1)));
            assertThat(pushes.poll(10, TimeUnit.SECONDS)).isNotNull();
            for (int i = 0; i < 100 && owner(endpoint).isPresent(); i++) {
                Thread.sleep(100);
            }
            assertThat(owner(endpoint)).isEmpty();
        } finally {
            pushService.stop(0);
        }
    }

    private void edit(Browser organizer, String eventId, String body) throws Exception {
        organizer.perform(put("/api/manage/events/" + eventId).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private static String event(String unitId, String description, String location, LocalDateTime start) {
        return """
                {"unitId":"%s","title":"推播茶會","description":"%s","location":"%s",
                 "startTime":"%s","endTime":"%s","capacity":5}
                """.formatted(unitId, description, location, start, start.plusHours(2));
    }

    private static String subscription(String endpoint, String p256dh, String auth) {
        return """
                {"endpoint":"%s","expirationTime":null,"keys":{"p256dh":"%s","auth":"%s"}}
                """.formatted(endpoint, p256dh, auth);
    }

    private String userId(String email) {
        return users.findByEmail(email).orElseThrow().getId();
    }

    private Optional<String> owner(String endpoint) {
        return jdbc.sql("SELECT user_id FROM push_subscriptions WHERE endpoint = ?")
                .param(endpoint).query(String.class).optional();
    }

    private List<String> endpointsOf(String userId) {
        return jdbc.sql("SELECT endpoint FROM push_subscriptions WHERE user_id = ?")
                .param(userId).query(String.class).list();
    }

    /** 瀏覽器 PushSubscription 的 p256dh：P-256 公鑰的未壓縮點 0x04||X||Y。 */
    private static String p256dh() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            byte[] x509 = generator.generateKeyPair().getPublic().getEncoded();
            // X.509 SubjectPublicKeyInfo 的結尾就是未壓縮點
            return BASE64URL.encodeToString(Arrays.copyOfRange(x509, x509.length - 65, x509.length));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String randomBase64url(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return BASE64URL.encodeToString(bytes);
    }
}
