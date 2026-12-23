ALTER TABLE notification ADD COLUMN withdrawn_at timestamptz;

CREATE INDEX notification_live_by_recipient
    ON notification (recipient_id, created_at DESC)
    WHERE withdrawn_at IS NULL;
