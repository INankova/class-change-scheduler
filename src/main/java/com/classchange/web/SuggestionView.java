package com.classchange.web;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.availability.SlotGrid;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.makeup.Attendance;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.NearMiss;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.proposal.Proposed;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Relaxation;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.Suggestion;
import com.classchange.makeup.Tier;
import com.classchange.makeup.Why;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.UnknownSessionException;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.stereotype.Component;

@Component
class SuggestionView {

    private static final int REASONS = 2;

    private final ClassSessionRepository sessions;
    private final ClassSeriesRepository allSeries;
    private final RoomRepository rooms;
    private final StudentRepository students;
    private final StudentGroupRepository groups;

    SuggestionView(ClassSessionRepository sessions, ClassSeriesRepository allSeries,
                   RoomRepository rooms, StudentRepository students,
                   StudentGroupRepository groups) {
        this.sessions = sessions;
        this.allSeries = allSeries;
        this.rooms = rooms;
        this.students = students;
        this.groups = groups;
    }

    SuggestionsResponse of(Proposed proposed, UUID originSessionId, WhoWillHear whoWillHear) {
        return switch (proposed.outcome()) {
            case Outcome.Found found -> found(found, proposed, originSessionId, whoWillHear);
            case Outcome.NothingFound nothing -> nothing(nothing, whoWillHear);
        };
    }

    private SuggestionsResponse found(Outcome.Found found, Proposed proposed,
                                      UUID originSessionId, WhoWillHear whoWillHear) {
        Origin origin = originOf(originSessionId);
        Map<UUID, String> roomCodes = roomCodesOf(found.ranking().all());
        List<SuggestedSlot> shown = new ArrayList<>();
        for (Suggestion suggestion : found.ranking().shown()) {
            shown.add(card(suggestion, proposed.idOf(suggestion.sitting()), origin, roomCodes));
        }
        List<RankedSlot> all = new ArrayList<>();
        for (Suggestion suggestion : found.ranking().all()) {
            all.add(row(suggestion, proposed.idOf(suggestion.sitting()), origin, roomCodes));
        }
        return new SuggestionsResponse(shown, all, relaxed(found.applied()), null, List.of(),
                whoWillHear);
    }

    private SuggestionsResponse nothing(Outcome.NothingFound nothing, WhoWillHear whoWillHear) {
        List<WhatBlockedIt> blocked = new ArrayList<>();
        for (NearMiss miss : nothing.nearMisses()) {
            blocked.add(new WhatBlockedIt(miss.date(), SlotGrid.timeOf(miss.startSlot()),
                    named(blocking(miss.blockedBy()))));
        }
        return new SuggestionsResponse(List.of(), List.of(), relaxed(nothing.everythingTried()),
                explain(nothing.why()), blocked, whoWillHear);
    }

    static List<BlockingDetail> blocking(List<Obstacle> obstacles) {
        List<BlockingDetail> details = new ArrayList<>();
        for (Obstacle obstacle : obstacles) {
            details.add(new BlockingDetail(obstacle.kind(), said(obstacle.kind()), List.of(),
                    obstacle.what()));
        }
        return details;
    }

    List<BlockingDetail> named(List<BlockingDetail> details) {
        Set<UUID> mentioned = new LinkedHashSet<>();
        details.forEach(detail -> mentioned.addAll(detail.what()));
        if (mentioned.isEmpty()) {
            return details;
        }
        Map<UUID, String> codes = new LinkedHashMap<>();
        for (StudentGroup group : groups.findAllById(mentioned)) {
            codes.put(group.getId(), group.getCode());
        }
        for (Room room : rooms.findAllById(mentioned)) {
            codes.put(room.getId(), room.getCode());
        }
        return details.stream()
                .map(detail -> new BlockingDetail(detail.kind(), detail.said(),
                        detail.what().stream().map(codes::get).filter(Objects::nonNull).sorted()
                                .toList(),
                        detail.what()))
                .toList();
    }

    private static LimitingFactor explain(Why why) {
        return switch (why) {
            case Why.OneThing(Blocker blocker, int frees) -> new LimitingFactor(Set.of(blocker),
                    "One thing is in the way: " + said(blocker)
                    + ". Relaxing it would free " + frees
                    + (frees == 1 ? " slot." : " slots."), frees);
            case Why.SeveralThings(Set<Blocker> each) -> new LimitingFactor(each,
                    "Several things are in the way at once: " + each.stream().sorted()
                            .map(SuggestionView::said).collect(Collectors.joining("; ")) + ".", 0);
        };
    }

    private Origin originOf(UUID sessionId) {
        ClassSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        ClassSeries series = allSeries.findById(session.getSeriesId())
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        return new Origin(session.getLocalDate(), series.getDefaultRoomId());
    }

    private Map<UUID, String> roomCodesOf(List<Suggestion> ranked) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (Suggestion suggestion : ranked) {
            for (Candidate half : halvesOf(suggestion.sitting())) {
                ids.add(half.roomId());
            }
        }
        Map<UUID, String> codes = new LinkedHashMap<>();
        for (Room room : rooms.findAllById(ids)) {
            codes.put(room.getId(), room.getCode());
        }
        return codes;
    }

    private SuggestedSlot card(Suggestion suggestion, UUID candidateId, Origin origin,
                               Map<UUID, String> codes) {
        RankedSlot row = row(suggestion, candidateId, origin, codes);
        return new SuggestedSlot(row.candidateId(), row.halves(), row.tier(),
                row.relativeToOriginal(), row.attendance(), row.reasons(),
                whoCannotAttend(suggestion.attendance()), row.total(), row.breakdown(), row.policyVersion(),
                row.preset(), row.relaxations());
    }

    private static RankedSlot row(Suggestion suggestion, UUID candidateId, Origin origin,
                                  Map<UUID, String> codes) {
        List<Half> halves = new ArrayList<>();
        for (Candidate sitting : halvesOf(suggestion.sitting())) {
            halves.add(half(sitting, suggestion.length(), codes));
        }
        Attendance attendance = suggestion.attendance();
        return new RankedSlot(candidateId, halves, suggestion.tier(),
                relativeTo(origin.date(), halves.getFirst().date()),
                new AttendanceSummary(attendance.canCome(), attendance.headcount()),
                reasons(suggestion, origin), suggestion.score().total(),
                suggestion.score().raw(), suggestion.score().policyVersion(),
                suggestion.score().preset(), relaxed(suggestion.relaxations()));
    }

    private static List<Candidate> halvesOf(Sitting sitting) {
        return switch (sitting) {
            case Sitting.Once(Candidate only) -> List.of(only);
            case Sitting.Twice(Candidate first, Candidate second) -> List.of(first, second);
        };
    }

    private static Half half(Candidate candidate, Duration length, Map<UUID, String> codes) {
        LocalTime starts = SlotGrid.timeOf(candidate.startSlot());
        return new Half(candidate.date(), starts, starts.plus(length), candidate.roomId(),
                codes.get(candidate.roomId()));
    }

    private static String relativeTo(LocalDate original, LocalDate candidate) {
        long days = ChronoUnit.DAYS.between(original, candidate);
        if (days == 0) {
            return "the same day";
        }
        if (days == 1) {
            return "1 day later";
        }
        if (days == -1) {
            return "1 day earlier";
        }
        return days > 0 ? days + " days later" : -days + " days earlier";
    }

    List<WhoCannotAttend> whoCannotAttend(Attendance attendance) {
        Map<UUID, Set<UUID>> keptAwayBy = attendance.keptAwayBy();
        if (keptAwayBy.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = new LinkedHashMap<>();
        for (Student student : students.findAllById(keptAwayBy.keySet())) {
            names.put(student.getId(), student.getDisplayName());
        }
        Set<UUID> clashing = new LinkedHashSet<>();
        keptAwayBy.values().forEach(clashing::addAll);
        Map<UUID, String> codes = new LinkedHashMap<>();
        for (StudentGroup group : groups.findAllById(clashing)) {
            codes.put(group.getId(), group.getCode());
        }
        List<WhoCannotAttend> kept = new ArrayList<>();
        keptAwayBy.forEach((student, elsewhere) -> {
            String name = names.get(student);
            if (name != null) {
                kept.add(new WhoCannotAttend(student, name, elsewhere.stream()
                        .map(codes::get).filter(Objects::nonNull).sorted().toList()));
            }
        });
        kept.sort(Comparator.comparing(WhoCannotAttend::name));
        return kept;
    }

    private static List<String> reasons(Suggestion suggestion, Origin origin) {
        List<String> said = new ArrayList<>();
        suggestion.score().weighted().entrySet().stream()
                .sorted(Map.Entry.<Criterion, Double>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(REASONS)
                .forEach(best -> said.add(reason(best.getKey(), suggestion, origin)));
        return said;
    }

    private static String reason(Criterion criterion, Suggestion suggestion, Origin origin) {
        Attendance attendance = suggestion.attendance();
        return switch (criterion) {
            case ATTENDANCE -> attendance.keptAwayBy().isEmpty()
                    ? "Everyone can attend"
                    : attendance.canCome() + " of " + attendance.headcount() + " can attend";
            case RECENCY -> "Soon after the class it replaces";
            case ADJACENCY -> "Next to a class the groups already have";
            case TIME_OF_DAY -> "At the kind of hour they usually have classes";
            case ROOM_FIT -> inTheUsualRoom(suggestion, origin)
                    ? "The room they usually have" : "The room is a good size for the group";
            case INSTRUCTOR_PREFERENCE -> "In a slot you said you prefer";
            case LOAD_BALANCE -> "A lighter day for you";
            case TRAVEL -> "No extra trip across campus";
        };
    }

    private static String said(Relaxation relaxation) {
        return switch (relaxation) {
            case LONGER_WINDOW -> "looked further ahead than usual";
            case LATER_TEACHING_HOURS -> "allowed later teaching hours";
            case LOWER_ATTENDANCE_FLOOR -> "accepted that fewer students can attend";
            case CAPACITY_FOR_THOSE_WHO_CAN_COME -> "sized the room for those who can come";
            case ONLY_REQUIRED_FEATURES -> "dropped the nice-to-have room features";
            case TWO_HALF_SESSIONS -> "split the class into two halves";
        };
    }

    private static String said(Blocker blocker) {
        return switch (blocker) {
            case PERIOD_BOUNDARY -> "outside the teaching period";
            case INSTRUCTOR -> "you are teaching something else";
            case GROUPS -> "the groups are in another class";
            case ROOM -> "no room of the right size is free";
            case NOTICE -> "too little notice for the students";
            case DAY_FULL -> "your teaching day is already full";
        };
    }

    private static List<Relaxed> relaxed(Set<Relaxation> relaxations) {
        return relaxations.stream()
                .sorted()
                .map(relaxation -> new Relaxed(relaxation, said(relaxation)))
                .toList();
    }

    private static boolean inTheUsualRoom(Suggestion suggestion, Origin origin) {
        return origin.usualRoomId() != null && halvesOf(suggestion.sitting()).stream()
                .allMatch(half -> origin.usualRoomId().equals(half.roomId()));
    }

    private record Origin(LocalDate date, UUID usualRoomId) {
    }

    record Half(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startsAt,
                @JsonFormat(pattern = "HH:mm") LocalTime endsAt, UUID roomId,
                String roomCode) {
    }

    record AttendanceSummary(int canAttend, int total) {
    }

    record WhoCannotAttend(UUID studentId, String name, List<String> clashesWith) {
    }

    record RankedSlot(UUID candidateId, List<Half> halves, Tier tier,
                      String relativeToOriginal, AttendanceSummary attendance,
                      List<String> reasons, double total, Map<Criterion, Double> breakdown,
                      int policyVersion, Preset preset, List<Relaxed> relaxations) {
    }

    record SuggestedSlot(UUID candidateId, List<Half> halves, Tier tier,
                         String relativeToOriginal, AttendanceSummary attendance,
                         List<String> reasons, List<WhoCannotAttend> whoCannotAttend,
                         double total, Map<Criterion, Double> breakdown, int policyVersion,
                         Preset preset, List<Relaxed> relaxations) {
    }

    record Relaxed(Relaxation kind, String said) {
    }

    record BlockingDetail(Blocker kind, String said, List<String> names, Set<UUID> what) {
    }

    record WhatBlockedIt(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startsAt,
                         List<BlockingDetail> blockedBy) {
    }

    record LimitingFactor(Set<Blocker> blockers, String said, int slotsItWouldFree) {
    }

    record WhoWillHear(int students, String yourMessage) {
    }

    record SuggestionsResponse(List<SuggestedSlot> shown, List<RankedSlot> all,
                               List<Relaxed> relaxationsApplied, LimitingFactor limitingFactor,
                               List<WhatBlockedIt> nearMisses, WhoWillHear whoWillHear) {
    }
}
