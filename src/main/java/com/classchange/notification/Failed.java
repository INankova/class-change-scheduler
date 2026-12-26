package com.classchange.notification;

import java.util.UUID;

public record Failed(UUID studentId, String name, String email, String reason) {
}
