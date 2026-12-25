package com.classchange.web;

import java.util.UUID;

import com.classchange.announcement.ChangeType;

public record Change(UUID announcementId, ChangeType type, String said, String reason,
                     boolean awaitingMakeup, Notified notified) {
}
