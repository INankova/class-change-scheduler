package com.classchange.web;

import java.nio.file.Files;
import java.nio.file.Path;

import com.classchange.support.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiSchemaTest extends AbstractIntegrationTest {

    private static final Path WRITTEN_TO = Path.of("target", "openapi.json");

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void mockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void theSchemaTheClientIsBuiltFromIsWrittenWhereTheBuildCanFindIt() throws Exception {
        String schema = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Files.createDirectories(WRITTEN_TO.getParent());
        Files.writeString(WRITTEN_TO, schema);
        JsonNode api = new ObjectMapper().readTree(schema);
        assertThat(api.at("/paths").fieldNames()).toIterable()
                .contains("/api/announcements/{announcementId}/makeup-suggestions");
        assertThat(api.at("/paths").fieldNames()).toIterable()
                .contains("/api/sessions/{sessionId}", "/api/instructors/me/awaiting-makeup",
                        "/api/announcements/{announcementId}/calendars",
                        "/api/announcements/{announcementId}/delivery",
                        "/api/students/me/week",
                        "/api/announcements/{announcementId}/feasibility",
                        "/api/announcements/{announcementId}/makeup-suggestions/manual",
                        "/api/notifications/{notificationId}/calendar",
                        "/api/notifications/stream",
                        "/api/announcements/{announcementId}/makeup-suggestions/{candidateId}"
                                + "/confirm");
        assertThat(api.at("/components/schemas").fieldNames()).toIterable()
                .contains("SuggestedSlot", "AttendanceSummary", "WhoCannotAttend",
                        "WeekSession", "Change", "Notified", "AnnounceChangeRequest",
                        "AffectedStudentsResponse", "Relaxed", "BlockingDetail",
                        "LimitingFactor", "WhatBlockedIt", "CalendarsResponse", "Calendar",
                        "Span", "WhoWillHear", "ConfirmedMakeup", "StaleProposal",
                        "DeliveryResponse", "Unread", "Failed", "InboxResponse", "InboxCard",
                        "Clash", "NewTime", "StudentWeekResponse", "StudentDay", "StudentHour",
                        "MadeUpFor", "FeasibilityResponse", "RoomChoice", "ChooseSlot",
                        "TookItByHand");
    }
}
