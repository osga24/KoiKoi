package koikoi.server.persistence;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 測試用 PostgreSQL（與 compose.yaml 同版本）。 */
@TestConfiguration(proxyBeanMethods = false)
public class TestDatabase {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:19-alpine");
    }
}
