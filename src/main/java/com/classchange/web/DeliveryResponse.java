package com.classchange.web;

import java.time.Instant;
import java.util.List;

import com.classchange.notification.Unread;

record DeliveryResponse(Instant notifiedAt, int notified, int read, int acknowledged,
                        int emailFailed, int emailNotSent, List<Unread> unread) {
}
