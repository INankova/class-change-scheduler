package com.classchange.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
class TheDoor {

    static final String BEARER_TOKEN = "bearer-token";

    private static final Logger log = LoggerFactory.getLogger(TheDoor.class);

    @Bean
    @Profile("!dev")
    SecurityFilterChain everyCallNamesItsCaller(HttpSecurity http) throws Exception {
        return stateless(http)
                .authorizeHttpRequests(who -> who
                        .requestMatchers(HttpMethod.GET, "/api/ack/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/notifications/stream").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .requestMatchers("/actuator/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2ResourceServer(bearer -> bearer.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    @Profile("dev")
    SecurityFilterChain theDevelopmentDoorStandsOpen(HttpSecurity http) throws Exception {
        log.warn("profile dev: nothing is authenticated and the caller is whoever the request"
                + " claims to be in {} or {}; never run a real deployment like this",
                WhoIsAsking.INSTRUCTOR_HEADER, WhoIsAsking.STUDENT_HEADER);
        return stateless(http)
                .authorizeHttpRequests(who -> who.anyRequest().permitAll())
                .build();
    }

    @Bean
    OpenAPI theDocumentSaysHowToKnock() {
        return new OpenAPI().components(new Components().addSecuritySchemes(BEARER_TOKEN,
                new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
    }

    private static HttpSecurity stateless(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }
}
