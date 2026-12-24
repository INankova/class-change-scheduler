package com.classchange.notification;

import java.util.UUID;

public record Unread(UUID studentId, String email) {
}
