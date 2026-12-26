ALTER TABLE change_announcement
    ADD COLUMN last_reminded_at timestamptz,
    ADD COLUMN auto_reminded_at timestamptz;

ALTER TABLE notification_delivery
    ADD COLUMN reminder boolean NOT NULL DEFAULT false;

CREATE INDEX change_announcement_awaiting_reminder
    ON change_announcement (status, auto_reminded_at);
