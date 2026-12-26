package com.classchange.notification;

import java.util.List;
import java.util.UUID;

public interface EmailSender {

    void send(List<UUID> notificationIds, boolean asReminder);
}
