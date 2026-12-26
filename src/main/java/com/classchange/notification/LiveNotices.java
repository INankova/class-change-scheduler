package com.classchange.notification;

import java.sql.PreparedStatement;
import java.util.List;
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
        tellAll(List.of(new LiveNotice(studentId, notificationId)));
    }

    void tellAll(List<LiveNotice> waiting) {
        if (waiting.isEmpty()) {
            return;
        }
        String[] payloads = waiting.stream()
                .map(json::writeValueAsString)
                .toArray(String[]::new);

        jdbc.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_notify(?, payload) FROM unnest(?) AS told(payload)");
            statement.setString(1, LiveNotice.CHANNEL);
            statement.setArray(2, connection.createArrayOf("text", payloads));
            return statement;
        }, rows -> null);
    }
}
