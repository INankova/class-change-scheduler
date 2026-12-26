package com.classchange.web;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.classchange.notification.LiveNotice;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class PostgresNotices implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(PostgresNotices.class);
    private static final Duration WAIT = Duration.ofMillis(250);
    private static final Duration BEFORE_TRYING_AGAIN = Duration.ofSeconds(2);

    private final DataSource database;
    private final NotificationStream stream;
    private final ObjectMapper json;
    private final Semaphore arrived = new Semaphore(0);

    private volatile boolean running;
    private volatile boolean onTheChannel;
    private Thread ear;

    PostgresNotices(DataSource database, NotificationStream stream, ObjectMapper json) {
        this.database = database;
        this.stream = stream;
        this.json = json;
    }

    @Override
    public void start() {
        running = true;
        stream.tellWhenSomeoneArrives(arrived::release);
        ear = Thread.ofPlatform().name("student-notices").daemon(true).start(this::listen);
    }

    @Override
    public void stop() {
        running = false;
        arrived.release();
        if (ear != null) {
            ear.interrupt();
            ear = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    boolean onTheChannel() {
        return onTheChannel;
    }

    private void listen() {
        while (running) {
            arrived.drainPermits();
            if (!stream.anyoneListening()) {
                waitForSomeone();
                continue;
            }
            try (Connection connection = database.getConnection()) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("LISTEN " + LiveNotice.CHANNEL);
                }
                PGConnection postgres = connection.unwrap(PGConnection.class);
                onTheChannel = true;
                while (running && stream.anyoneListening() && !connection.isClosed()) {
                    hand(postgres.getNotifications(Math.toIntExact(WAIT.toMillis())));
                }
            } catch (Exception lost) {
                if (running) {
                    onTheChannel = false;
                    log.warn("the live notice channel dropped and will be opened again: {}",
                            lost.getMessage());
                    pause(BEFORE_TRYING_AGAIN);
                }
            }
        }
    }

    private void hand(PGNotification[] heard) {
        if (heard == null) {
            return;
        }
        for (PGNotification notice : heard) {
            stream.deliver(json.readValue(notice.getParameter(), LiveNotice.class));
        }
    }

    private void waitForSomeone() {
        onTheChannel = false;
        try {
            arrived.tryAcquire(BEFORE_TRYING_AGAIN.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }

    private void pause(Duration how) {
        try {
            Thread.sleep(how);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }
}
