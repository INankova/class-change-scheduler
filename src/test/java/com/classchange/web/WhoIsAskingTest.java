package com.classchange.web;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.TheWebApp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WhoIsAskingTest extends AbstractIntegrationTest {

    private static final String WEEK = "/api/instructors/me/week";
    private static final String INBOX = "/api/notifications";
    private static final String STREAM = "/api/notifications/stream";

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
    void nothingThisAppServesReadsTheIdentifierOutOfTheRequestItself() {
        List<String> reading = handlers.getHandlerMethods().values().stream()
                .filter(handler -> handler.getBeanType().getPackageName()
                        .startsWith("com.classchange"))
                .flatMap(handler -> Stream.of(handler.getMethodParameters())
                        .filter(parameter -> parameter.hasParameterAnnotation(RequestHeader.class))
                        .map(parameter -> handler.getMethod().getName()))
                .toList();

        assertThat(reading).isEmpty();
    }

    @Test
    void theSignedLinkAsksForNoCallerAtAll() {
        List<MethodParameter> asked = handlers.getHandlerMethods().values().stream()
                .filter(handler -> handler.getBeanType() == AckController.class)
                .flatMap(handler -> Stream.of(handler.getMethodParameters()))
                .filter(parameter -> Caller.class.isAssignableFrom(parameter.getParameterType()))
                .toList();

        assertThat(asked).isEmpty();
    }

    @Test
    void aTokenThatNamesSomebodyThisSystemDoesNotKnowIsRefused() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-02")
                        .with(jwt().jwt(token -> token.subject("the-dean")
                                .claim("role", "instructor"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aStudentsTokenDoesNotOpenAnInstructorsEndpoint() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-02")
                        .with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString())
                                .claim("role", "student"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aTokenThatSaysNothingAboutARoleIsNobodyInParticular() throws Exception {
        mvc.perform(get(INBOX).with(jwt().jwt(token ->
                        token.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void theLiveStreamTakesItsWatcherFromATicketBecauseItCanCarryNoHeader() throws Exception {
        mvc.perform(get(STREAM).param("studentId", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());

        mvc.perform(get(STREAM).with(jwt().jwt(token ->
                        token.subject(UUID.randomUUID().toString()).claim("role", "student"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theDocumentSaysEveryEndpointWithACallerNeedsAToken() throws Exception {
        JsonNode api = new ObjectMapper().readTree(mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(api.at("/components/securitySchemes/bearer-token/scheme").asText())
                .isEqualTo("bearer");
        assertThat(api.at("/paths/~1api~1instructors~1me~1week/get/security/0")
                .has("bearer-token")).isTrue();
        assertThat(api.at("/paths/~1api~1notifications~1stream-ticket/post/security/0")
                .has("bearer-token")).isTrue();
        assertThat(api.at("/paths/~1api~1ack~1{token}/get").has("security")).isFalse();
    }

    @Test
    void theDocumentNamesTheTicketTheStreamWantsInsteadOfATokenItCannotCarry()
            throws Exception {
        JsonNode stream = new ObjectMapper().readTree(mvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString())
                .at("/paths/~1api~1notifications~1stream/get");

        assertThat(stream.has("security")).isFalse();
        assertThat(stream.at("/parameters").findValuesAsText("name")).contains("ticket");
    }
}
