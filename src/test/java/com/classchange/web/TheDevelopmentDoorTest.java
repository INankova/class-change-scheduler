package com.classchange.web;

import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.TheWebApp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("dev")
class TheDevelopmentDoorTest extends AbstractIntegrationTest {

    private static final String WEEK = "/api/instructors/me/week";

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void mockMvc() {
        mvc = TheWebApp.asItIsServed(context);
    }

    @Test
    void underThisProfileTheHeaderIsEnoughToSayWhoIsAsking() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16")
                        .header(WhoIsAsking.INSTRUCTOR_HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isOk());
    }

    @Test
    void whatIsMissingHereIsTheHeaderRatherThanACredential() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16"))
                .andExpect(status().isBadRequest());
    }
}
