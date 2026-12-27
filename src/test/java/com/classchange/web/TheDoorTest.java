package com.classchange.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.TheWebApp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TheDoorTest extends AbstractIntegrationTest {

    private static final String SIGNED_LINK = "/api/ack/{token}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlers;

    private MockMvc mvc;

    @BeforeEach
    void mockMvc() {
        mvc = TheWebApp.asItIsServed(context);
    }

    @Test
    void everyEndpointOfThisApiTurnsAwayARequestThatNamesNobody() throws Exception {
        List<String> answered = openWithoutACredential();

        assertThat(answered).isEmpty();
    }

    @Test
    void theHeaderThatUsedToSayWhoIsAskingIsNowAHeaderLikeAnyOther() throws Exception {
        mvc.perform(get("/api/instructors/me/week")
                        .param("from", "2026-03-02")
                        .header(WhoIsAsking.INSTRUCTOR_HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theSignedLinkStaysOpenBecauseTheLinkItselfIsTheCredential() throws Exception {
        mvc.perform(get("/api/ack/not-a-token-anyone-signed"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthAnswersWithoutACredentialBecauseWhateverRunsThisHasNone() throws Exception {
        int answered = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();

        assertThat(answered).isNotIn(401, 403);
    }

    @Test
    void whatTheActuatorKnowsBeyondHealthIsNotForEveryone() throws Exception {
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    void theDocumentTheClientIsBuiltFromStaysReadable() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    private List<String> openWithoutACredential() throws Exception {
        List<String> answered = new java.util.ArrayList<>();
        for (var mapped : handlers.getHandlerMethods().entrySet()) {
            RequestMappingInfo where = mapped.getKey();
            Set<String> paths = where.getPathPatternsCondition() == null
                    ? Set.of() : where.getPathPatternsCondition().getPatternValues();
            for (String path : paths) {
                if (!path.startsWith("/api/") || path.equals(SIGNED_LINK)) {
                    continue;
                }
                HttpMethod how = where.getMethodsCondition().getMethods().stream().findFirst()
                        .map(method -> HttpMethod.valueOf(method.name())).orElse(HttpMethod.GET);
                int status = mvc.perform(request(how, filledIn(path)))
                        .andReturn().getResponse().getStatus();
                if (status != 401) {
                    answered.add(how + " " + path + " answered " + status);
                }
            }
        }
        return answered;
    }

    private static String filledIn(String path) {
        return path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
    }
}
