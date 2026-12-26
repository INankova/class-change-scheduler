package com.classchange.web;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.classchange.support.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WhoIsAskingTest extends AbstractIntegrationTest {

    private static final String WEEK = "/api/instructors/me/week";
    private static final String INBOX = "/api/notifications";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlers;

    private MockMvc mvc;

    @BeforeEach
    void mockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void nothingThisAppServesReadsTheIdentifierOutOfTheRequestItself() {
        List<String> readingItThemselves = handlers.getHandlerMethods().values().stream()
                .filter(handler -> handler.getBeanType().getPackageName()
                        .startsWith("com.classchange"))
                .flatMap(handler -> Stream.of(handler.getMethodParameters())
                        .filter(parameter -> parameter.hasParameterAnnotation(RequestHeader.class))
                        .map(parameter -> handler.getMethod().getName() + "("
                                + named(parameter) + ")"))
                .toList();

        assertThat(readingItThemselves).isEmpty();
    }

    @Test
    void theSignedLinkAsksForNoCallerAtAll() {
        assertThat(Stream.of(AckController.class.getDeclaredMethods())
                .flatMap(method -> Stream.of(method.getParameterTypes()))
                .filter(Caller.class::isAssignableFrom))
                .isEmpty();
    }

    @Test
    void aRequestThatSaysNothingAboutWhoIsAskingIsRefusedBeforeTheHandlerRuns() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(INBOX))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anIdentifierThatIsNotAnIdentifierIsRefusedRatherThanBreakingTheServer() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16")
                        .header(WhoIsAsking.INSTRUCTOR_HEADER, "the-dean"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aStudentIdentifierDoesNotOpenAnInstructorEndpoint() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16")
                        .header(WhoIsAsking.STUDENT_HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theLiveStreamIsTheOneCallerThatDoesNotTravelInAHeader() throws Exception {
        mvc.perform(get(INBOX + "/stream")
                        .header(WhoIsAsking.STUDENT_HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theDocumentStillSaysHowEachEndpointLearnsWhoIsAsking() throws Exception {
        String written = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode paths = new ObjectMapper().readTree(written).get("paths");

        assertThat(asksFor(paths, "/api/announcements", "post"))
                .contains(WhoIsAsking.INSTRUCTOR_HEADER + " in header");
        assertThat(asksFor(paths, INBOX, "get"))
                .contains(WhoIsAsking.STUDENT_HEADER + " in header");
        assertThat(asksFor(paths, INBOX + "/stream", "get"))
                .contains(WhoIsAsking.WATCHER_PARAM + " in query");
    }

    private static List<String> asksFor(JsonNode paths, String path, String verb) {
        List<String> asked = new java.util.ArrayList<>();
        for (JsonNode parameter : paths.get(path).get(verb).withArray("parameters")) {
            if (parameter.get("required").asBoolean()) {
                asked.add(parameter.get("name").asText() + " in " + parameter.get("in").asText());
            }
        }
        return asked;
    }

    private static String named(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        return header == null ? "?" : header.value();
    }
}
