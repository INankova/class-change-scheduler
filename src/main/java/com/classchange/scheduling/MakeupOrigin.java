package com.classchange.scheduling;

import java.util.UUID;

public record MakeupOrigin(UUID sessionId, UUID originSessionId) {
}
