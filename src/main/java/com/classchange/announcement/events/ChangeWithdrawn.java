package com.classchange.announcement.events;

import java.util.UUID;

public record ChangeWithdrawn(UUID announcementId, UUID actorInstructorId) {
}
