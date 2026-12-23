package com.classchange.notification;

import java.util.UUID;

public interface EmailSender {

    void send(UUID notificationId);
}
