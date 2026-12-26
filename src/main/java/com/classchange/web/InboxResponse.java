package com.classchange.web;

import java.util.List;

record InboxResponse(List<InboxCard> items, int page, int size, long total, long unread) {
}
