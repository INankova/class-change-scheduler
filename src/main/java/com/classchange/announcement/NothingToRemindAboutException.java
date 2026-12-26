package com.classchange.announcement;

import java.util.UUID;

public class NothingToRemindAboutException extends IllegalStateException {

    NothingToRemindAboutException(UUID announcementId, String why) {
        super("announcement " + announcementId + " cannot be reminded about: " + why);
    }
}
