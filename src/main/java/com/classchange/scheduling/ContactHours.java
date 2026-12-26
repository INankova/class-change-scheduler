package com.classchange.scheduling;

import java.time.Duration;
import java.util.UUID;

import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContactHours {

    private final InstructorRepository instructors;

    ContactHours(InstructorRepository instructors) {
        this.instructors = instructors;
    }

    @Transactional(readOnly = true)
    public Duration mostInADayFor(UUID instructorId) {
        return instructors.findById(instructorId)
                .map(Instructor::getMaxDailyContactHours)
                .filter(hours -> hours > 0)
                .map(hours -> Duration.ofHours(hours.longValue()))
                .orElse(Duration.ZERO);
    }
}
