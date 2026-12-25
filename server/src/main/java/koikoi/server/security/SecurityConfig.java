package koikoi.server.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/**
 * 這裡只分「要不要登入」；誰能做什麼由 {@code core} 依角色檢查。
 * 登入由 {@link koikoi.server.api.AuthApi} 以信箱驗證碼完成，合約見 docs/api.md。
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http.authorizeHttpRequests(auth -> auth
                        // 單一路徑段的 *，不會放行 /api/events/{id}/check-ins/**
                        .requestMatchers(HttpMethod.GET, "/api/session", "/api/events", "/api/events/*",
                                "/api/units", "/api/units/*", "/api/images/*", "/api/users/*", "/api/categories",
                                "/api/announcements", "/api/certificates/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/code", "/api/auth/verify").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        // API 以外只有前端靜態檔與錯誤頁
                        .anyRequest().permitAll())
                .csrf(csrf -> csrf.spa())
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                // 前端不需要登入後跳回原頁；不關掉的話每個 401 都會建立一筆 session
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        return http.build();
    }
}
