package com.classchange.notification;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class DispatchConfig {

    @Bean
    DispatchWindow dispatchWindow(
            @Value("${classchange.notification.coalesce-window}") Duration coalesce,
            @Value("${classchange.notification.urgency-threshold}") Duration urgency,
            @Value("${classchange.notification.quiet-hours-from}") LocalTime quietFrom,
            @Value("${classchange.notification.quiet-hours-to}") LocalTime quietTo) {
        return new DispatchWindow(coalesce, urgency, quietFrom, quietTo);
    }

    @Bean
    AckToken ackToken(@Value("${classchange.notification.ack-secret}") String secret,
                      @Value("${classchange.notification.ack-link-life}") Duration life) {
        return new AckToken(secret, life);
    }

    @Bean
    Backoff retryBackoff(
            @Value("${classchange.notification.retry-backoff}") List<Duration> steps) {
        return new Backoff(steps);
    }
}
