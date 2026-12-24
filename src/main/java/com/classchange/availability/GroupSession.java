package com.classchange.availability;

import java.util.UUID;

public record GroupSession(int day, int fromSlot, int toSlot, UUID buildingId) {
}
