package com.classchange.scheduling;

import java.sql.SQLException;

import org.springframework.dao.DataAccessException;

final class OverlapDetection {

    private static final String EXCLUSION_VIOLATION = "23P01";
    private static final String DEADLOCK_DETECTED = "40P01";

    private OverlapDetection() {
    }

    static boolean lostTheRace(DataAccessException e) {
        if (!(e.getMostSpecificCause() instanceof SQLException sql)) {
            return false;
        }
        String state = sql.getSQLState();
        return EXCLUSION_VIOLATION.equals(state) || DEADLOCK_DETECTED.equals(state);
    }
}
