package com.classchange.announcement;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.events.MovedTo;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.proposal.ChosenSlot;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.makeup.proposal.StaleProposalException;
import com.classchange.makeup.proposal.StillStands;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingService;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.RoomUnavailableException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TakesTheRoom {

    private final StillStands stillStands;
    private final Proposals proposals;
    private final AnnouncementService announcements;
    private final RoomBookingService bookings;
    private final ClassSessionRepository sessions;
    private final ClassSeriesRepository allSeries;
    private final RoomRepository rooms;
    private final ConfirmationMetrics metrics;

    TakesTheRoom(StillStands stillStands, Proposals proposals, AnnouncementService announcements,
                 RoomBookingService bookings, ClassSessionRepository sessions,
                 ClassSeriesRepository allSeries, RoomRepository rooms,
                 ConfirmationMetrics metrics) {
        this.metrics = metrics;
        this.stillStands = stillStands;
        this.proposals = proposals;
        this.announcements = announcements;
        this.bookings = bookings;
        this.sessions = sessions;
        this.allSeries = allSeries;
        this.rooms = rooms;
    }

    @Transactional
    public UUID take(UUID announcementId, UUID instructorId, UUID candidateId, Instant asked) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        ChosenSlot chosen = stillStands.asItStandsNow(announcementId, mine.getSessionId(),
                candidateId, asked);

        ClassSession origin = sessions.findById(mine.getSessionId()).orElseThrow();
        ClassSeries series = allSeries.findById(origin.getSeriesId()).orElseThrow();
        UUID makeupSession = takeTheRoomAndMakeTheSession(announcementId, chosen, origin, series);
        proposals.confirm(chosen.proposalId(), candidateId, makeupSession, asked);
        metrics.theyTook(chosen);
        announcements.makeupConfirmed(announcementId, asMovedTo(chosen, series));
        return makeupSession;
    }

    private UUID takeTheRoomAndMakeTheSession(UUID announcementId, ChosenSlot chosen,
                                              ClassSession origin, ClassSeries series) {
        ZonedDateTime starts = chosen.date().atTime(chosen.startTime())
                .atZone(chosen.campusZone());
        ZonedDateTime ends = starts.plus(series.getDuration());
        RoomBooking booking;
        ClassSession makeup;
        try {
            booking = bookings.book(chosen.roomId(), starts.toInstant(), ends.toInstant());
            makeup = sessions.saveAndFlush(ClassSession.makeupOf(origin.getId(),
                    series.getId(), origin.getInstructorId(), starts, ends, booking.getId()));
            bookings.heldFor(booking.getId(), makeup.getId());
        } catch (RoomUnavailableException e) {
            throw new StaleProposalException(announcementId, chosen.candidateId(),
                    List.of(new Obstacle(Blocker.ROOM, Set.of(chosen.roomId()))));
        }
        return makeup.getId();
    }

    private MovedTo asMovedTo(ChosenSlot chosen, ClassSeries series) {
        return new MovedTo(chosen.date(), chosen.startTime(),
                chosen.startTime().plus(series.getDuration()),
                rooms.findById(chosen.roomId()).map(Room::getCode).orElse(""),
                chosen.date().atTime(chosen.startTime()).atZone(chosen.campusZone()).toInstant());
    }
}
