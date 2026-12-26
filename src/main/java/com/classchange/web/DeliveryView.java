package com.classchange.web;

import java.time.Instant;

import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.notification.DeliveryReport;
import org.springframework.stereotype.Component;

@Component
class DeliveryView {

    DeliveryResponse of(ChangeAnnouncement announcement, DeliveryReport report) {
        Instant notifiedAt = announcement.getNotifiedAt();
        int told = report.notified();
        int waiting = report.unread().size();
        int unreachable = report.failed().size();

        return new DeliveryResponse(notifiedAt, heard(notifiedAt, told, waiting, unreachable),
                said(notifiedAt, told, waiting, unreachable), told, report.read(),
                report.acknowledged(), report.unread(), report.failed());
    }

    private static Heard heard(Instant notifiedAt, int told, int waiting, int unreachable) {
        if (notifiedAt == null) {
            return Heard.NOT_SENT;
        }
        if (unreachable > 0) {
            return Heard.TROUBLE;
        }
        if (told == 0 || waiting == told) {
            return Heard.NOBODY_YET;
        }
        return waiting == 0 ? Heard.EVERYONE : Heard.SOME;
    }

    private static String said(Instant notifiedAt, int told, int waiting, int unreachable) {
        if (notifiedAt == null) {
            return "Not sent yet";
        }
        if (told == 0) {
            return "Nobody to tell";
        }
        if (unreachable > 0) {
            return unreachable == 1 ? "1 student could not be emailed"
                    : unreachable + " students could not be emailed";
        }
        if (waiting == told) {
            return told == 1 ? "The one student has not opened it yet"
                    : "None of the " + told + " have opened it yet";
        }
        if (waiting > 0) {
            return waiting + " of " + told + " have not opened it yet";
        }
        return told == 1 ? "The one student has opened it" : "All " + told + " have opened it";
    }
}
