package com.ftthplanner;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Real PostGIS for integration tests (same major versions as docker-compose). */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    public static final DockerImageName POSTGIS =
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres");

    @Bean
    @ServiceConnection(name = "postgres")
    PostgreSQLContainer<?> postgis() {
        return new PostgreSQLContainer<>(POSTGIS);
    }
}
