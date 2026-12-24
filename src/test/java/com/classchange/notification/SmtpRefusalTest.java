package com.classchange.notification;

import java.util.Map;

import jakarta.mail.Address;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

import static org.assertj.core.api.Assertions.assertThat;

class SmtpRefusalTest {

    private static final Address[] GONE = { addressOf("s1@example.edu") };
    private static final Address[] NONE = {};

    private static Address addressOf(String address) {
        InternetAddress parsed = new InternetAddress();
        parsed.setAddress(address);
        return parsed;
    }

    @Test
    void anAddressRejectedForGoodIsRecognisedAsSuch() {
        SendFailedException refused = new SendFailedException("550 no such user",
                new RuntimeException(), NONE, NONE, GONE);

        assertThat(SmtpRefusal.permanentlyRejected(refused)).contains("s1@example.edu");
    }

    @Test
    void anAddressMerelyUnreachableForNowIsNotRejectedForGood() {
        SendFailedException forGood = new SendFailedException("550 no such user",
                new RuntimeException(), NONE, NONE, GONE);
        SendFailedException forNow = new SendFailedException("451 try later",
                new RuntimeException(), NONE, GONE, NONE);

        assertThat(SmtpRefusal.permanentlyRejected(forGood)).isPresent();
        assertThat(SmtpRefusal.permanentlyRejected(forNow)).isEmpty();
    }

    @Test
    void aRefusalSpringWrappedPerMessageIsStillFound() {
        MailSendException wrapped = new MailSendException(Map.of("message",
                new SendFailedException("550 no such user", new RuntimeException(), NONE, NONE,
                        GONE)));

        assertThat(SmtpRefusal.permanentlyRejected(wrapped)).contains("s1@example.edu");
    }

    @Test
    void aRefusalBuriedUnderACauseIsStillFound() {
        IllegalStateException buried = new IllegalStateException("sending blew up",
                new SendFailedException("550 no such user", new RuntimeException(), NONE, NONE,
                        GONE));

        assertThat(SmtpRefusal.permanentlyRejected(buried)).contains("s1@example.edu");
    }

    @Test
    void aFailureThatNamesNoAddressAtAllIsNotARefusal() {
        assertThat(SmtpRefusal.permanentlyRejected(new SendFailedException("550 no such user",
                new RuntimeException(), NONE, NONE, GONE))).isPresent();
        assertThat(SmtpRefusal.permanentlyRejected(new SendFailedException("something went wrong")))
                .isEmpty();
    }

    @Test
    void aTransportThatIsSimplyDownIsNotARefusal() {
        assertThat(SmtpRefusal.permanentlyRejected(new MailSendException("gave up",
                new SendFailedException("550 no such user", new RuntimeException(), NONE, NONE,
                        GONE)))).isPresent();
        assertThat(SmtpRefusal.permanentlyRejected(
                new MailSendException("the SMTP host is unreachable"))).isEmpty();
    }
}
