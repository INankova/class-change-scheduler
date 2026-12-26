package com.classchange.makeup.proposal;

import java.util.UUID;

public record FreeRoom(UUID roomId, int capacity, boolean free, boolean tight) {
}
