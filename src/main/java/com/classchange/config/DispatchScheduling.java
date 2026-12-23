package com.classchange.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "classchange.notification.dispatch-on-a-timer",
        havingValue = "true", matchIfMissing = true)
class DispatchScheduling {
}
