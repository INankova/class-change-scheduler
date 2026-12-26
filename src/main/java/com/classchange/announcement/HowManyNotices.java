package com.classchange.announcement;

import java.util.UUID;

public final class HowManyNotices {

    private HowManyNotices() {
    }

    public static int forOneAnnouncement(int affectedStudents, UUID coverInstructorId) {
        return affectedStudents + (coverInstructorId == null ? 1 : 2);
    }
}
