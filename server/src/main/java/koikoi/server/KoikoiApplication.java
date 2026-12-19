package koikoi.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// 只用信箱驗證碼登入，不需要預設的帳號密碼
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class KoikoiApplication {
    public static void main(String[] args) {
        SpringApplication.run(KoikoiApplication.class, args);
    }
}
