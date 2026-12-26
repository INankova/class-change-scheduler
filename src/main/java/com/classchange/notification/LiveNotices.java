package com.classchange.notification;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class LiveNotices {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    LiveNotices(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    void tell(UUID studentId, UUID notificationId) {
        jdbc.query("SELECT pg_notify(?, ?)", rows -> null, LiveNotice.CHANNEL,
                json.writeValueAsString(new LiveNotice(studentId, notificationId)));
    }
}
