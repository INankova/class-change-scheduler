package com.classchange.scheduling;

import java.util.UUID;

public record AffectedGroup(UUID groupId, String code, int memberCount) {
}
