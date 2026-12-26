package com.classchange.web;

import java.time.Instant;
import java.util.List;

import com.classchange.notification.Failed;
import com.classchange.notification.Unread;

record DeliveryResponse(Instant notifiedAt, Heard heard, String said, int notified, int read,
                        int acknowledged, List<Unread> unread, List<Failed> failed,
                        Instant lastRemindedAt, boolean canRemind, String reminders) {
}
