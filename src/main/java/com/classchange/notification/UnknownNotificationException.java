package com.classchange.notification;

import java.util.UUID;

public class UnknownNotificationException extends IllegalArgumentException {

    public UnknownNotificationException(UUID notificationId) {
        super("no notification " + notificationId + " for this recipient");
    }
}
