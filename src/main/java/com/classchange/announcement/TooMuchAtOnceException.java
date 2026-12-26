package com.classchange.announcement;

import java.time.Instant;

public class TooMuchAtOnceException extends IllegalStateException {

    private final transient Instant roomAgainAt;
    private final transient String plainly;

    private TooMuchAtOnceException(String message, Instant roomAgainAt, String plainly) {
        super(message);
        this.roomAgainAt = roomAgainAt;
        this.plainly = plainly;
    }

    static TooMuchAtOnceException tooManyAnnouncements(int made, int ceiling, Instant roomAgainAt) {
        return new TooMuchAtOnceException(
                "the instructor has announced " + made + " changes in the last hour, "
                        + "which is the ceiling of " + ceiling,
                roomAgainAt,
                "You have announced " + made + " changes in the last hour, which is as many as "
                        + "this hour allows.");
    }

    static TooMuchAtOnceException tooManyNotifications(int asked, int alreadySent, int ceiling,
                                                       Instant roomAgainAt) {
        return new TooMuchAtOnceException(
                "the instructor has sent " + alreadySent + " notifications in the last hour and "
                        + "this one would send " + asked + ", over the ceiling of " + ceiling,
                roomAgainAt,
                "This would send " + asked + " notifications and you have "
                        + Math.max(0, ceiling - alreadySent) + " left this hour.");
    }

    static TooMuchAtOnceException inOneGo(int asked, int ceiling) {
        return new TooMuchAtOnceException(
                "one announcement of " + asked + " notifications is over the ceiling of " + ceiling
                        + " an hour by itself",
                null,
                "This would send " + asked + " notifications, and no announcement may send more "
                        + "than " + ceiling + " in an hour. Split it, or ask an administrator.");
    }

    public Instant getRoomAgainAt() {
        return roomAgainAt;
    }

    public String getPlainly() {
        return plainly;
    }
}
