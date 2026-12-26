package com.classchange.notification;

import java.util.UUID;

public record Unread(UUID studentId, String name, String email) {
}
