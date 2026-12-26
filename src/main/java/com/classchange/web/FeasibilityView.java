package com.classchange.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.makeup.Attendance;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.proposal.FreeRoom;
import com.classchange.makeup.proposal.Verdict;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomRepository;
import com.classchange.web.SuggestionView.AttendanceSummary;
import com.classchange.web.SuggestionView.BlockingDetail;
import org.springframework.stereotype.Component;

@Component
class FeasibilityView {

    private final SuggestionView slots;
    private final RoomRepository rooms;

    FeasibilityView(SuggestionView slots, RoomRepository rooms) {
        this.slots = slots;
        this.rooms = rooms;
    }

    FeasibilityResponse of(Verdict verdict, UUID roomId) {
        return switch (verdict) {
            case Verdict.OutOfReach(var date, var startTime, String why) ->
                    new FeasibilityResponse(date, startTime, null, null, false, why, List.of(),
                            null, List.of(), List.of());
            case Verdict.Weighed weighed -> weighed(weighed, roomId);
        };
    }

    private FeasibilityResponse weighed(Verdict.Weighed weighed, UUID roomId) {
        List<BlockingDetail> inTheWay = slots.named(SuggestionView.blocking(weighed.inTheWay()));
        Attendance attendance = weighed.attendance();
        return new FeasibilityResponse(weighed.date(), weighed.startTime(),
                weighed.startTime().plus(weighed.length()), weighed.campusZone().getId(),
                weighed.canBeTaken(), said(weighed, inTheWay, roomId), inTheWay,
                new AttendanceSummary(attendance.canCome(), attendance.headcount()),
                slots.whoCannotAttend(attendance), choices(weighed.rooms()));
    }

    private List<RoomChoice> choices(List<FreeRoom> free) {
        Map<UUID, String> codes = new LinkedHashMap<>();
        for (Room room : rooms.findAllById(free.stream().map(FreeRoom::roomId).toList())) {
            codes.put(room.getId(), room.getCode());
        }
        List<RoomChoice> choices = new ArrayList<>();
        for (FreeRoom room : free) {
            choices.add(new RoomChoice(room.roomId(), codes.get(room.roomId()), room.capacity(),
                    room.free(), room.tight(), said(room)));
        }
        return choices;
    }

    private static String said(FreeRoom room) {
        if (!room.free()) {
            return "taken then";
        }
        return room.tight()
                ? room.capacity() + " seats, enough only for those who can come"
                : room.capacity() + " seats";
    }

    private static String said(Verdict.Weighed weighed, List<BlockingDetail> inTheWay,
                               UUID roomId) {
        if (!weighed.canBeTaken()) {
            if (inTheWay.stream().anyMatch(detail -> detail.kind() == Blocker.INSTRUCTOR)) {
                return "You are teaching something else then.";
            }
            return roomId == null ? "No room is free then." : "That room is taken then.";
        }
        Attendance attendance = weighed.attendance();
        String whoCanCome = attendance.keptAwayBy().isEmpty()
                ? "everyone can attend"
                : attendance.canCome() + " of " + attendance.headcount() + " students can attend";
        if (inTheWay.isEmpty()) {
            return "Nothing is in the way and " + whoCanCome + ".";
        }
        return "You can still take this hour, but " + inTheWay.stream()
                .filter(detail -> detail.kind() != Blocker.ROOM)
                .filter(detail -> detail.kind() != Blocker.INSTRUCTOR)
                .map(BlockingDetail::said)
                .collect(Collectors.joining("; ")) + " — " + whoCanCome + ".";
    }
}
