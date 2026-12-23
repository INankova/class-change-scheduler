package com.classchange.announcement;

import java.util.UUID;

public class WithdrawalTooLateException extends IllegalStateException {

    public WithdrawalTooLateException(UUID announcementId) {
        super("the grace period for announcement " + announcementId
                + " has ended and the email has gone out; announce a correction instead");
    }
}
