package com.classchange.notification;

import java.util.Arrays;
import java.util.Optional;

import jakarta.mail.Address;
import jakarta.mail.SendFailedException;
import org.springframework.mail.MailSendException;

final class SmtpRefusal {

    private SmtpRefusal() {
    }

    static Optional<String> permanentlyRejected(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            Optional<String> rejected = rejectedBy(cause);
            if (rejected.isPresent()) {
                return rejected;
            }
            if (cause instanceof MailSendException wrapped) {
                Optional<String> perMessage = wrapped.getFailedMessages().values().stream()
                        .map(SmtpRefusal::permanentlyRejected)
                        .flatMap(Optional::stream)
                        .findFirst();
                if (perMessage.isPresent()) {
                    return perMessage;
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<String> rejectedBy(Throwable cause) {
        if (!(cause instanceof SendFailedException refused)) {
            return Optional.empty();
        }
        Address[] invalid = refused.getInvalidAddresses();
        return invalid == null || invalid.length == 0
                ? Optional.empty()
                : Arrays.stream(invalid).findFirst().map(Address::toString);
    }
}
