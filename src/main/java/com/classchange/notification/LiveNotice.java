package com.classchange.notification;

import java.util.UUID;

public record LiveNotice(UUID studentId, UUID notificationId) {

    public static final String CHANNEL = "student_notice";
}
