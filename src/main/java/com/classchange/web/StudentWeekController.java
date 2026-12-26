package com.classchange.web;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.identity.GroupMembershipRepository;
import com.classchange.scheduling.ClassSessionRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/students/me")
class StudentWeekController {

    private static final int DAYS_IN_A_WEEK = 7;

    private final GroupMembershipRepository memberships;
    private final ClassSessionRepository sessions;
    private final StudentWeekView view;

    StudentWeekController(GroupMembershipRepository memberships, ClassSessionRepository sessions,
                          StudentWeekView view) {
        this.memberships = memberships;
        this.sessions = sessions;
        this.view = view;
    }

    @GetMapping("/week")
    StudentWeekResponse week(@RequestHeader("X-Student-Id") UUID studentId,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                             LocalDate from) {
        LocalDate to = from.plusDays(DAYS_IN_A_WEEK - 1L);
        List<UUID> groupIds = memberships.findGroupIdsOf(studentId, from, to);
        Map<LocalDate, List<StudentHour>> byDate = groupIds.isEmpty()
                ? Map.of()
                : view.of(studentId, sessions.findWeekOfGroups(groupIds, from, to)).stream()
                        .collect(Collectors.groupingBy(StudentHour::localDate));

        List<StudentDay> days = new ArrayList<>(DAYS_IN_A_WEEK);
        for (int offset = 0; offset < DAYS_IN_A_WEEK; offset++) {
            LocalDate date = from.plusDays(offset);
            days.add(new StudentDay(date, byDate.getOrDefault(date, List.of())));
        }
        return new StudentWeekResponse(from, to, days);
    }
}
