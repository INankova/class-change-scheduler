package com.classchange.web;

import java.util.UUID;

import com.classchange.notification.InboxItem;
import com.classchange.notification.StudentInbox;
import com.classchange.notification.UnknownNotificationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
class NotificationInboxController {

    private static final int LARGEST_PAGE = 100;

    private final StudentInbox inbox;

    NotificationInboxController(StudentInbox inbox) {
        this.inbox = inbox;
    }

    @GetMapping
    InboxResponse inbox(@RequestHeader("X-Student-Id") UUID studentId,
                        @RequestParam(defaultValue = "false") boolean unread,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
        Page<InboxItem> found = inbox.of(studentId, unread,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, LARGEST_PAGE)));
        return new InboxResponse(found.getContent(), found.getNumber(), found.getSize(),
                found.getTotalElements(), inbox.unreadCount(studentId));
    }

    @PostMapping("/{notificationId}/read")
    InboxItem open(@RequestHeader("X-Student-Id") UUID studentId,
                   @PathVariable UUID notificationId) {
        return inbox.open(studentId, notificationId);
    }

    @PostMapping("/{notificationId}/acknowledge")
    InboxItem acknowledge(@RequestHeader("X-Student-Id") UUID studentId,
                          @PathVariable UUID notificationId) {
        return inbox.acknowledge(studentId, notificationId);
    }

    @ExceptionHandler(UnknownNotificationException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal unknownNotification(UnknownNotificationException e) {
        return new Refusal(e.getMessage());
    }
}
