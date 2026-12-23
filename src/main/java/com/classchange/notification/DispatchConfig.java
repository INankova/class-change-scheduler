package com.classchange.notification;

import java.time.Duration;
import java.time.LocalTime;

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
}
