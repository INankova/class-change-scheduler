package com.classchange.makeup.proposal;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import com.classchange.makeup.Attendance;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Obstacle;

public sealed interface Verdict {

    record OutOfReach(LocalDate date, LocalTime startTime, String why) implements Verdict {
    }

    record Weighed(LocalDate date, LocalTime startTime, Duration length, ZoneId campusZone,
                   List<Obstacle> inTheWay, Attendance attendance,
                   List<FreeRoom> rooms) implements Verdict {

        public Weighed {
            inTheWay = List.copyOf(inTheWay);
            rooms = List.copyOf(rooms);
        }

        public boolean canBeTaken() {
            return inTheWay.stream().noneMatch(
                    obstacle -> obstacle.kind() == Blocker.ROOM
                            || obstacle.kind() == Blocker.INSTRUCTOR);
        }
    }
}
