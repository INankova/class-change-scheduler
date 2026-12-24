package com.classchange.notification;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.classchange.identity.InstructorRepository;
import com.classchange.identity.StudentRepository;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class MailEmailSender implements EmailSender {

    private final NotificationRepository notices;
    private final AckLink links;
    private final StudentRepository students;
    private final InstructorRepository instructors;
    private final JavaMailSender mail;
    private final ObjectMapper json;
    private final String from;
    private final Clock clock;

    MailEmailSender(NotificationRepository notices, AckLink links, StudentRepository students,
                    InstructorRepository instructors, JavaMailSender mail, ObjectMapper json,
                    @Value("${classchange.notification.from}") String from, Clock clock) {
        this.notices = notices;
        this.links = links;
        this.students = students;
        this.instructors = instructors;
        this.mail = mail;
        this.json = json;
        this.from = from;
        this.clock = clock;
    }

    @Override
    public void send(List<UUID> notificationIds) {
        List<Notification> found = notices.findAllById(notificationIds);
        if (found.size() != notificationIds.size()) {
            throw new UnknownNotificationException(notificationIds.getFirst());
        }
        List<Noticed> items = found.stream()
                .map(notice -> new Noticed(notice.getKind(),
                        json.readValue(notice.getPayload(), NoticePayload.class)))
                .sorted(Comparator.comparing(Noticed::when))
                .toList();
        NoticeMail body = NoticeMail.of(found.getFirst().getRecipientStudentId() == null
                ? null
                : links.forNotices(notificationIds), items);
        Instant stamp = clock.instant();

        MimeMessage message = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(addressOf(found.getFirst()));
            helper.setSubject(body.subject());
            helper.setText(body.text(), body.html());
            for (Noticed item : items) {
                NoticeCalendar.of(item.kind(), item.facts(), domainOf(from), stamp)
                        .ifPresent(ics -> attach(helper, nameFor(item), ics));
            }
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException("the notice could not be turned into an email", e);
        }
        try {
            mail.send(message);
        } catch (MailException e) {
            Optional<String> rejected = SmtpRefusal.permanentlyRejected(e);
            if (rejected.isPresent()) {
                throw new EmailRefusedForeverException(rejected.get(), e.getMessage());
            }
            throw e;
        }
    }

    private static String nameFor(Noticed item) {
        return item.facts().courseCode() + "-" + item.facts().localDate() + ".ics";
    }

    private static void attach(MimeMessageHelper helper, String name, String ics) {
        try {
            helper.addAttachment(name,
                    new ByteArrayResource(ics.getBytes(StandardCharsets.UTF_8)),
                    "text/calendar; charset=UTF-8");
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException("the calendar file could not be attached", e);
        }
    }

    private static String domainOf(String address) {
        return address.substring(address.indexOf('@') + 1);
    }

    private String addressOf(Notification notice) {
        if (notice.getRecipientStudentId() != null) {
            return students.findById(notice.getRecipientStudentId())
                    .orElseThrow(() -> new IllegalStateException(
                            "notification " + notice.getId() + " points at a student who is gone"))
                    .getEmail();
        }
        return instructors.findById(notice.getRecipientInstructorId())
                .orElseThrow(() -> new IllegalStateException(
                        "notification " + notice.getId() + " points at an instructor who is gone"))
                .getEmail();
    }
}
