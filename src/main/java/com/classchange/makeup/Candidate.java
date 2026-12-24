package com.classchange.makeup;

import java.time.LocalDate;
import java.util.UUID;

public record Candidate(LocalDate date, int startSlot, UUID roomId) {
}
