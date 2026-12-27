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
    private final StreamTickets tickets;

    NotificationInboxController(StudentInbox inbox, InboxView view, NotificationStream live,
                                StreamTickets tickets) {
        this.inbox = inbox;
        this.view = view;
        this.live = live;
        this.tickets = tickets;
    }

    @GetMapping
    InboxResponse inbox(Caller.Student who,
                        @RequestParam(defaultValue = "false") boolean unread,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
        Page<InboxItem> found = inbox.of(who.id(), unread,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, LARGEST_PAGE)));
        return new InboxResponse(view.of(who.id(), found.getContent()), found.getNumber(),
                found.getSize(), found.getTotalElements(), inbox.unreadCount(who.id()));
    }

    @PostMapping("/stream-ticket")
    StreamTicketResponse ticketForTheStream(Caller.Student who) {
        return new StreamTicketResponse(tickets.issueTo(who.id()),
                StreamTickets.GOOD_FOR.toSeconds());
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(Caller.Watcher who) {
        return live.open(who.id());
    }

    @PostMapping("/{notificationId}/read")
    InboxCard open(Caller.Student who,
                   @PathVariable UUID notificationId) {
        return only(view.of(who.id(), List.of(inbox.open(who.id(), notificationId))));
    }

    @PostMapping("/{notificationId}/acknowledge")
    InboxCard acknowledge(Caller.Student who,
                          @PathVariable UUID notificationId) {
        return only(view.of(who.id(), List.of(inbox.acknowledge(who.id(), notificationId))));
    }

    @GetMapping("/{notificationId}/calendar")
    ResponseEntity<byte[]> calendar(Caller.Student who,
                                    @PathVariable UUID notificationId) {
        CalendarFile file = inbox.calendarFor(who.id(), notificationId)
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
