package com.classchange.announcement.events;

public record ChangeReminded(ChangeAnnounced announced, boolean nudgeTheUnread) {
}
