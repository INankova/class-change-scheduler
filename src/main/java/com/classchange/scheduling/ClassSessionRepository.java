package com.classchange.scheduling;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassSessionRepository extends JpaRepository<ClassSession, UUID> {

    List<ClassSession> findBySeriesIdOrderByStartsAt(UUID seriesId);

    boolean existsByOriginSessionIdAndStatusIn(UUID originSessionId,
                                              java.util.Collection<SessionStatus> statuses);

    @Query("""
            SELECT new com.classchange.scheduling.ScheduledHour(
                s.id, c.code, c.title, s.startsAt, s.endsAt, s.localDate, s.localStartTime,
                s.zoneId, s.status, r.code)
            FROM ClassSession s
            JOIN ClassSeries ser ON ser.id = s.seriesId
            JOIN Course c ON c.id = ser.courseId
            LEFT JOIN RoomBooking b ON b.id = s.roomBookingId
            LEFT JOIN Room r ON r.id = b.roomId
            WHERE s.id = :sessionId
            """)
    java.util.Optional<ScheduledHour> describe(@Param("sessionId") UUID sessionId);

    @Query("""
            SELECT new com.classchange.scheduling.ScheduledHour(
                s.id, c.code, c.title, s.startsAt, s.endsAt, s.localDate, s.localStartTime,
                s.zoneId, s.status, r.code)
            FROM ClassSession s
            JOIN ClassSeries ser ON ser.id = s.seriesId
            JOIN Course c ON c.id = ser.courseId
            LEFT JOIN RoomBooking b ON b.id = s.roomBookingId
            LEFT JOIN Room r ON r.id = b.roomId
            WHERE s.id IN :sessionIds
            ORDER BY s.startsAt, c.code
            """)
    List<ScheduledHour> describeAll(@Param("sessionIds") java.util.Collection<UUID> sessionIds);

    @Query("""
            SELECT new com.classchange.scheduling.ScheduledHour(
                s.id, c.code, c.title, s.startsAt, s.endsAt, s.localDate, s.localStartTime,
                s.zoneId, s.status, r.code)
            FROM ClassSession s
            JOIN ClassSeries ser ON ser.id = s.seriesId
            JOIN Course c ON c.id = ser.courseId
            LEFT JOIN RoomBooking b ON b.id = s.roomBookingId
            LEFT JOIN Room r ON r.id = b.roomId
            WHERE s.instructorId = :instructorId
              AND s.localDate BETWEEN :from AND :to
            ORDER BY s.startsAt, c.code
            """)
    List<ScheduledHour> findWeekOf(@Param("instructorId") UUID instructorId,
                                   @Param("from") java.time.LocalDate from,
                                   @Param("to") java.time.LocalDate to);

    @Query("""
            SELECT new com.classchange.scheduling.ScheduledHour(
                s.id, c.code, c.title, s.startsAt, s.endsAt, s.localDate, s.localStartTime,
                s.zoneId, s.status, r.code)
            FROM ClassSession s
            JOIN ClassSeries ser ON ser.id = s.seriesId
            JOIN Course c ON c.id = ser.courseId
            LEFT JOIN RoomBooking b ON b.id = s.roomBookingId
            LEFT JOIN Room r ON r.id = b.roomId
            WHERE ser.id IN (SELECT taught.id FROM ClassSeries taught
                             JOIN taught.groupIds attending
                             WHERE attending IN :groupIds)
              AND s.status IN :statuses
              AND s.startsAt < :until
              AND s.endsAt > :from
            ORDER BY s.startsAt, c.code
            """)
    List<ScheduledHour> findHoursOfGroupsBetween(@Param("groupIds") java.util.Collection<UUID> groupIds,
                                                 @Param("statuses") java.util.Collection<SessionStatus> statuses,
                                                 @Param("from") java.time.Instant from,
                                                 @Param("until") java.time.Instant until);

    @Query("""
            SELECT new com.classchange.scheduling.ScheduledHour(
                s.id, c.code, c.title, s.startsAt, s.endsAt, s.localDate, s.localStartTime,
                s.zoneId, s.status, r.code)
            FROM ClassSession s
            JOIN ClassSeries ser ON ser.id = s.seriesId
            JOIN Course c ON c.id = ser.courseId
            LEFT JOIN RoomBooking b ON b.id = s.roomBookingId
            LEFT JOIN Room r ON r.id = b.roomId
            WHERE ser.id IN (SELECT taught.id FROM ClassSeries taught
                             JOIN taught.groupIds attending
                             WHERE attending IN :groupIds)
              AND s.localDate BETWEEN :from AND :to
            ORDER BY s.startsAt, c.code
            """)
    List<ScheduledHour> findWeekOfGroups(@Param("groupIds") java.util.Collection<UUID> groupIds,
                                         @Param("from") java.time.LocalDate from,
                                         @Param("to") java.time.LocalDate to);

    @Query("""
            SELECT new com.classchange.scheduling.MakeupOrigin(s.id, s.originSessionId)
            FROM ClassSession s
            WHERE s.id IN :sessionIds AND s.originSessionId IS NOT NULL
            """)
    List<MakeupOrigin> findOriginsOf(@Param("sessionIds") java.util.Collection<UUID> sessionIds);
}
