package com.classchange.notification;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;

import com.classchange.identity.InstructorRepository;
import com.classchange.identity.StudentRepository;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class MailEmailSender implements EmailSender {

    private final NotificationRepository notices;
    private final StudentRepository students;
    private final InstructorRepository instructors;
    private final JavaMailSender mail;
    private final ObjectMapper json;
    private final String from;
    private final Clock clock;

    MailEmailSender(NotificationRepository notices, StudentRepository students,
                    InstructorRepository instructors, JavaMailSender mail, ObjectMapper json,
                    @Value("${classchange.notification.from}") String from, Clock clock) {
        this.notices = notices;
        this.students = students;
        this.instructors = instructors;
        this.mail = mail;
        this.json = json;
        this.from = from;
        this.clock = clock;
    }

    @Override
    public void send(UUID notificationId) {
        Notification notice = notices.findById(notificationId)
                .orElseThrow(() -> new UnknownNotificationException(notificationId));
        NoticePayload facts = json.readValue(notice.getPayload(), NoticePayload.class);
        NoticeMail body = NoticeMail.of(notice.getKind(), facts);
        MimeMessage message = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(addressOf(notice));
            helper.setSubject(body.subject());
            helper.setText(body.text(), body.html());
            NoticeCalendar.of(notice.getKind(), facts, domainOf(from), clock.instant())
                    .ifPresent(ics -> attach(helper, ics));
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException("the notice could not be turned into an email", e);
        }
        mail.send(message);
    }

    private static void attach(MimeMessageHelper helper, String ics) {
        try {
            helper.addAttachment("change.ics",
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
