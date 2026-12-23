package com.classchange.web;

import java.util.List;

import com.classchange.notification.InboxItem;

record InboxResponse(List<InboxItem> items, int page, int size, long total, long unread) {
}
