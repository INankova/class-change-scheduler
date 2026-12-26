package com.classchange.availability;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Occupancy {

    private static final String BUSY_INSTRUCTORS = """
            SELECT instructor_id AS subject_id, starts_at, ends_at
            FROM class_session
            WHERE instructor_id IN (:ids)
              AND status IN ('SCHEDULED', 'MAKEUP')
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            UNION ALL
            SELECT subject_id, starts_at, ends_at
            FROM unavailability
            WHERE subject_type = 'INSTRUCTOR'
              AND subject_id IN (:ids)
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            """;

    private static final String TAUGHT_BY_INSTRUCTORS = """
            SELECT instructor_id AS subject_id, starts_at, ends_at
            FROM class_session
            WHERE instructor_id IN (:ids)
              AND status IN ('SCHEDULED', 'MAKEUP')
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            """;

    private static final String BUSY_GROUPS = """
            SELECT member.group_id AS subject_id, meeting.starts_at, meeting.ends_at
            FROM class_session meeting
            JOIN class_series_group member ON member.series_id = meeting.series_id
            WHERE member.group_id IN (:ids)
              AND meeting.status IN ('SCHEDULED', 'MAKEUP')
              AND meeting.during
                  && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            UNION ALL
            SELECT subject_id, starts_at, ends_at
            FROM unavailability
            WHERE subject_type = 'GROUP'
              AND subject_id IN (:ids)
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            """;

    private static final String BUSY_ROOMS = """
            SELECT room_id AS subject_id, starts_at, ends_at
            FROM room_booking
            WHERE room_id IN (:ids)
              AND status = 'ACTIVE'
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            UNION ALL
            SELECT subject_id, starts_at, ends_at
            FROM unavailability
            WHERE subject_type = 'ROOM'
              AND subject_id IN (:ids)
              AND during && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            """;

    private static final String GROUP_MEETINGS = """
            SELECT member.group_id AS subject_id, meeting.starts_at, meeting.ends_at,
                   venue.building_id
            FROM class_session meeting
            JOIN class_series_group member ON member.series_id = meeting.series_id
            JOIN room_booking booking ON booking.id = meeting.room_booking_id
            JOIN room venue ON venue.id = booking.room_id
            WHERE member.group_id IN (:ids)
              AND meeting.status IN ('SCHEDULED', 'MAKEUP')
              AND meeting.during
                  && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            """;

    private final JdbcClient jdbc;

    Occupancy(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Map<UUID, long[]> instructorsBusy(Collection<UUID> ids, List<LocalDate> days,
                                             ZoneId zone) {
        return busy(BUSY_INSTRUCTORS, ids, days, zone);
    }

    @Transactional(readOnly = true)
    public Map<UUID, long[]> instructorsTeaching(Collection<UUID> ids, List<LocalDate> days,
                                                 ZoneId zone) {
        return busy(TAUGHT_BY_INSTRUCTORS, ids, days, zone);
    }

    @Transactional(readOnly = true)
    public Map<UUID, long[]> groupsBusy(Collection<UUID> ids, List<LocalDate> days, ZoneId zone) {
        return busy(BUSY_GROUPS, ids, days, zone);
    }

    @Transactional(readOnly = true)
    public Map<UUID, long[]> roomsBusy(Collection<UUID> ids, List<LocalDate> days, ZoneId zone) {
        return busy(BUSY_ROOMS, ids, days, zone);
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<GroupSession>> groupMeetings(Collection<UUID> ids, List<LocalDate> days,
                                                       ZoneId zone) {
        Map<UUID, List<GroupSession>> meetings = new LinkedHashMap<>();
        for (UUID id : ids) {
            meetings.put(id, new ArrayList<>());
        }
        if (meetings.isEmpty() || days.isEmpty()) {
            return meetings;
        }
        for (Meeting held : meetingsOf(ids, days, zone)) {
            for (int day = 0; day < days.size(); day++) {
                long mask = SlotGrid.coveredOn(days.get(day), zone, held.from(), held.to());
                if (mask == 0L) {
                    continue;
                }
                meetings.get(held.subjectId()).add(new GroupSession(day,
                        Long.numberOfTrailingZeros(mask),
                        Long.SIZE - Long.numberOfLeadingZeros(mask), held.buildingId()));
            }
        }
        meetings.replaceAll((id, held) -> List.copyOf(held));
        return meetings;
    }

    private List<Meeting> meetingsOf(Collection<UUID> ids, List<LocalDate> days, ZoneId zone) {
        return jdbc.sql(GROUP_MEETINGS)
                .param("ids", ids)
                .param("from", utc(days.getFirst().atStartOfDay(zone).toInstant()))
                .param("to", utc(days.getLast().plusDays(1).atStartOfDay(zone).toInstant()))
                .query((rs, row) -> new Meeting(rs.getObject("subject_id", UUID.class),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("ends_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("building_id", UUID.class)))
                .list();
    }

    private Map<UUID, long[]> busy(String sql, Collection<UUID> ids, List<LocalDate> days,
                                   ZoneId zone) {
        Map<UUID, long[]> masks = new LinkedHashMap<>();
        for (UUID id : ids) {
            masks.put(id, new long[days.size()]);
        }
        if (masks.isEmpty() || days.isEmpty()) {
            return masks;
        }
        for (Commitment taken : commitments(sql, ids, days, zone)) {
            long[] mask = masks.get(taken.subjectId());
            for (int day = 0; day < days.size(); day++) {
                mask[day] |= SlotGrid.coveredOn(days.get(day), zone, taken.from(), taken.to());
            }
        }
        return masks;
    }

    private List<Commitment> commitments(String sql, Collection<UUID> ids, List<LocalDate> days,
                                         ZoneId zone) {
        return jdbc.sql(sql)
                .param("ids", ids)
                .param("from", utc(days.getFirst().atStartOfDay(zone).toInstant()))
                .param("to", utc(days.getLast().plusDays(1).atStartOfDay(zone).toInstant()))
                .query((rs, row) -> new Commitment(rs.getObject("subject_id", UUID.class),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("ends_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    private static OffsetDateTime utc(Instant moment) {
        return OffsetDateTime.ofInstant(moment, ZoneOffset.UTC);
    }

    private record Commitment(UUID subjectId, Instant from, Instant to) {
    }

    private record Meeting(UUID subjectId, Instant from, Instant to, UUID buildingId) {
    }
}
