package koikoi.server;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;
import koikoi.core.auth.MailSender;
import koikoi.server.persistence.TestDatabase;

/** JSON API 測試共用：真的 PostgreSQL 與 Spring Session，加上模擬瀏覽器與收驗證碼的信箱。 */
// 驗證碼同一信箱 60 秒內只能寄一次，所以每個測試用不同的信箱登入
@SpringBootTest(properties = "koikoi.admin-emails=koikoi.admin@yuntech.edu.tw,koikoi.root@yuntech.edu.tw")
@AutoConfigureMockMvc
@Import({TestDatabase.class, ApiTestSupport.TestBeans.class})
abstract class ApiTestSupport {
    private static final Pattern CODE = Pattern.compile("[0-9A-Z]{6}");

    @Autowired
    MockMvc mvc;
    @Autowired
    CapturingMail mail;

    /** 走完整的登入（驗證碼、首次設定），回傳已登入的瀏覽器。 */
    Browser login(String email, String name) throws Exception {
        Browser b = new Browser();
        b.get("/api/session").andExpect(status().isOk());
        b.post("/api/auth/code", "{\"email\":\"" + email + "\"}").andExpect(status().isNoContent());
        b.post("/api/auth/verify", "{\"code\":\"" + mail.codes.get(email) + "\"}").andExpect(status().isOk());
        b.post("/api/auth/welcome", "{\"name\":\"" + name + "\",\"consent\":true}").andExpect(status().isOk());
        return b;
    }

    static String json(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path).toString();
    }

    /** 模擬瀏覽器：記住 SESSION 與 XSRF-TOKEN cookie，每個請求都帶上 X-XSRF-TOKEN 標頭（同前端）。 */
    class Browser {
        final Map<String, Cookie> cookies = new HashMap<>();

        ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
            if (!cookies.isEmpty()) {
                request.cookie(cookies.values().toArray(Cookie[]::new));
            }
            Cookie xsrf = cookies.get("XSRF-TOKEN");
            if (xsrf != null) {
                request.header("X-XSRF-TOKEN", xsrf.getValue());
            }
            ResultActions actions = mvc.perform(request);
            for (Cookie c : actions.andReturn().getResponse().getCookies()) {
                if (c.getMaxAge() == 0) {
                    cookies.remove(c.getName());
                } else {
                    cookies.put(c.getName(), c);
                }
            }
            return actions;
        }

        ResultActions get(String path) throws Exception {
            return perform(MockMvcRequestBuilders.get(path));
        }

        ResultActions post(String path, String body) throws Exception {
            return perform(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body));
        }
    }

    /** 收集寄出的驗證碼。 */
    static class CapturingMail implements MailSender {
        final Map<String, String> codes = new ConcurrentHashMap<>();

        @Override
        public void send(String to, String subject, String text, String html) {
            Matcher m = CODE.matcher(text);
            if (m.find()) {
                codes.put(to, m.group());
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestBeans {
        @Bean
        @Primary
        CapturingMail capturingMail() {
            return new CapturingMail();
        }
    }
}
