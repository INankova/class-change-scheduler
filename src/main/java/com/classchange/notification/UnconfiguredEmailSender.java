package com.classchange.notification;

import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
class UnconfiguredEmailSender implements EmailSender {

    @Override
    public void send(UUID notificationId) {
        throw new MailTransportNotConfiguredException();
    }
}
