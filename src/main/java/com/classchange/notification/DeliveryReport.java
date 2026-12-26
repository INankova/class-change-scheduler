package com.classchange.notification;

import java.util.List;

public record DeliveryReport(int notified, int read, int acknowledged, int emailFailed,
                             int emailNotSent, List<Unread> unread, List<Failed> failed) {
}
