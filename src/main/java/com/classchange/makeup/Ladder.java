package com.classchange.makeup;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;

public final class Ladder {

    private Ladder() {
    }

    public static Climb climb(Function<Set<Relaxation>, Attempt> attempts, Instant notBefore) {
        Set<Relaxation> loosened = new LinkedHashSet<>();
        Climb reached = tryWith(attempts, loosened, notBefore);
        for (Relaxation rung : Relaxation.values()) {
            if (!reached.ranking().all().isEmpty()) {
                return reached;
            }
            loosened.add(rung);
            reached = tryWith(attempts, loosened, notBefore);
        }
        return reached;
    }

    private static Climb tryWith(Function<Set<Relaxation>, Attempt> attempts,
                                 Set<Relaxation> loosened, Instant notBefore) {
        Set<Relaxation> applied = Set.copyOf(loosened);
        Attempt attempt = attempts.apply(applied);
        List<Candidate> found = SlotFinder.find(attempt.snapshot(), notBefore);
        refuseWhatIsNeverRelaxed(attempt.snapshot(), found);
        return new Climb(Ranking.of(attempt.snapshot(), found, attempt.policy(), applied),
                applied);
    }

    private static void refuseWhatIsNeverRelaxed(AvailabilitySnapshot snapshot,
                                                 List<Candidate> found) {
        for (Candidate candidate : found) {
            RoomSlots room = roomOf(snapshot, candidate.roomId());
            if (!room.features().containsAll(snapshot.requiredFeatures())) {
                throw new IllegalStateException("room " + room.roomId() + " does not have "
                        + snapshot.requiredFeatures() + ", which is never relaxed");
            }
            int whoCanCome = SubScores.whoCanCome(snapshot, candidate);
            if (room.capacity() < whoCanCome) {
                throw new IllegalStateException("room " + room.roomId() + " seats "
                        + room.capacity() + " but " + whoCanCome
                        + " can come, which is never relaxed");
            }
        }
    }

    private static RoomSlots roomOf(AvailabilitySnapshot snapshot, UUID roomId) {
        for (RoomSlots room : snapshot.eligibleRooms()) {
            if (room.roomId().equals(roomId)) {
                return room;
            }
        }
        throw new IllegalStateException("room " + roomId + " is not one the snapshot offers");
    }
}
