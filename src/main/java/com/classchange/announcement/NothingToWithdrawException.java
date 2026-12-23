package com.classchange.announcement;

import java.util.UUID;

public class NothingToWithdrawException extends IllegalStateException {

    public NothingToWithdrawException(UUID announcementId, AnnouncementStatus status) {
        super("announcement " + announcementId + " is " + status
                + ", so there is nothing to take back");
    }
}
