package com.classchange.notification;

public record DeliveryTally(int notified, int read, int acknowledged, int emailFailed,
                            int emailNotSent) {
}
