package com.classchange.web;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.classchange.notification.CalendarFile;
import com.classchange.notification.InboxItem;
import com.classchange.notification.StudentInbox;
import com.classchange.notification.UnknownNotificationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/notifications")
class NotificationInboxController {

    private static final int LARGEST_PAGE = 100;

    private final StudentInbox inbox;
    private final InboxView view;
    private final NotificationStream live;

    NotificationInboxController(StudentInbox inbox, InboxView view, NotificationStream live) {
        this.inbox = inbox;
        this.view = view;
        this.live = live;
    }

    @GetMapping
    InboxResponse inbox(@RequestHeader("X-Student-Id") UUID studentId,
                        @RequestParam(defaultValue = "false") boolean unread,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
        Page<InboxItem> found = inbox.of(studentId, unread,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, LARGEST_PAGE)));
        return new InboxResponse(view.of(studentId, found.getContent()), found.getNumber(),
                found.getSize(), found.getTotalElements(), inbox.unreadCount(studentId));
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@RequestParam UUID studentId) {
        return live.open(studentId);
    }

    @PostMapping("/{notificationId}/read")
    InboxCard open(@RequestHeader("X-Student-Id") UUID studentId,
                   @PathVariable UUID notificationId) {
        return only(view.of(studentId, List.of(inbox.open(studentId, notificationId))));
    }

    @PostMapping("/{notificationId}/acknowledge")
    InboxCard acknowledge(@RequestHeader("X-Student-Id") UUID studentId,
                          @PathVariable UUID notificationId) {
        return only(view.of(studentId, List.of(inbox.acknowledge(studentId, notificationId))));
    }

    @GetMapping("/{notificationId}/calendar")
    ResponseEntity<byte[]> calendar(@RequestHeader("X-Student-Id") UUID studentId,
                                    @PathVariable UUID notificationId) {
        CalendarFile file = inbox.calendarFor(studentId, notificationId)
                .orElseThrow(() -> new UnknownNotificationException(notificationId));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.name()).build().toString())
                .body(file.ics().getBytes(StandardCharsets.UTF_8));
    }

    @ExceptionHandler(UnknownNotificationException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal unknownNotification(UnknownNotificationException e) {
        return new Refusal(e.getMessage());
    }

    private static InboxCard only(List<InboxCard> cards) {
        return cards.getFirst();
    }
}
