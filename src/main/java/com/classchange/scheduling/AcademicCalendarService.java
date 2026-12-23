package com.classchange.scheduling;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class AcademicCalendarService {

    private final JdbcClient jdbc;

    AcademicCalendarService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<LocalDate> missingDates(UUID termId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        SELECT CAST(d AS date) AS missing_date
                        FROM generate_series(CAST(:from AS date), CAST(:to AS date), interval '1 day') AS d
                        WHERE NOT EXISTS (
                            SELECT 1 FROM academic_calendar c
                            WHERE c.term_id = :termId AND c.calendar_date = CAST(d AS date))
                        ORDER BY missing_date
                        """)
                .param("termId", termId)
                .param("from", from)
                .param("to", to)
                .query(LocalDate.class)
                .list();
    }

    public void assertFullCoverage(UUID termId, LocalDate from, LocalDate to) {
        List<LocalDate> missing = missingDates(termId, from, to);
        if (!missing.isEmpty()) {
            throw new IncompleteCalendarException(termId, missing);
        }
    }

    public List<LocalDate> teachingDays(UUID termId, LocalDate from, LocalDate to) {
        assertFullCoverage(termId, from, to);
        return jdbc.sql("""
                        SELECT calendar_date FROM academic_calendar
                        WHERE term_id = :termId
                          AND calendar_date BETWEEN :from AND :to
                          AND kind = 'TEACHING'
                        ORDER BY calendar_date
                        """)
                .param("termId", termId)
                .param("from", from)
                .param("to", to)
                .query(LocalDate.class)
                .list();
    }
}
