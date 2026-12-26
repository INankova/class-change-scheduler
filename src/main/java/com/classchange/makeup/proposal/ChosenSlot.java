package com.classchange.makeup.proposal;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

public record ChosenSlot(UUID proposalId, UUID candidateId, LocalDate date, LocalTime startTime,
                         UUID roomId, ZoneId campusZone, int place, boolean pickedByHand) {
}
