package com.classchange.web;

import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.TheWebApp;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StreamTicketTest extends AbstractIntegrationTest {

    private static final UUID STUDENT = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TheWebApp.signedInAsTheRequestSays(context);
    }

    @Test
    void theStreamIsTheOneWayInThatNoHeaderCanOpen() throws Exception {
        mvc.perform(get("/api/notifications/stream"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void somebodyElsesGuessIsNotATicket() throws Exception {
        mvc.perform(get("/api/notifications/stream").param("ticket", "have-a-nice-day"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAStudentWhoIsSignedInCanAskForOne() throws Exception {
        mvc.perform(post("/api/notifications/stream-ticket"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theTicketSaysHowLongItIsGoodForAndItIsNotLong() throws Exception {
        mvc.perform(post("/api/notifications/stream-ticket")
                        .header(WhoIsAsking.STUDENT_HEADER, STUDENT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secondsValid").value((int) StreamTickets.GOOD_FOR
                        .toSeconds()));

        assertThat(StreamTickets.GOOD_FOR.toMinutes()).isZero();
    }

    @Test
    void aTicketOpensTheStreamOnceAndIsSpentDoingIt() throws Exception {
        String ticket = aTicket();

        mvc.perform(get("/api/notifications/stream").param("ticket", ticket))
                .andExpect(request().asyncStarted());

        mvc.perform(get("/api/notifications/stream").param("ticket", ticket))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aTicketNobodyUsedGoesStaleAnyway() throws Exception {
        String ticket = aTicket();

        testClock.moveTo(testClock.instant().plus(StreamTickets.GOOD_FOR).plusSeconds(1));

        mvc.perform(get("/api/notifications/stream").param("ticket", ticket))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theTicketIsNotTheSessionToken() throws Exception {
        String ticket = aTicket();

        assertThat(ticket).doesNotContain(STUDENT.toString());
        mvc.perform(post("/api/notifications/stream-ticket")
                        .header(WhoIsAsking.STUDENT_HEADER, ticket))
                .andExpect(status().isForbidden());
    }

    @Test
    void twoTicketsForTheSameStudentAreNotTheSameTicket() throws Exception {
        assertThat(aTicket()).isNotEqualTo(aTicket());
    }

    private String aTicket() throws Exception {
        String given = mvc.perform(post("/api/notifications/stream-ticket")
                        .header(WhoIsAsking.STUDENT_HEADER, STUDENT.toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(given, "$.ticket");
    }
}
