package com.classchange.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(properties = { "classchange.notification.dispatch-on-a-timer=false",
        "classchange.notification.ack-secret=a-test-secret-long-enough-to-mean-something" })
@Import({ AbstractIntegrationTest.Containers.class, TestClockConfig.class })
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MovableClock testClock;

    @BeforeEach
    void everyTestStartsAtTheSameMoment() {
        testClock.moveTo(TestClockConfig.START);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                    .withDatabaseName("classchange")
                    .withEnv("TZ", "UTC")
                    .withEnv("PGTZ", "UTC");
        }
    }
}
