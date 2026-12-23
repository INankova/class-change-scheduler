CREATE TABLE notification (
    id uuid PRIMARY KEY,
    announcement_id uuid NOT NULL REFERENCES change_announcement (id),
    recipient_student_id uuid,
    recipient_instructor_id uuid,
    recipient_id uuid GENERATED ALWAYS AS
        (COALESCE(recipient_student_id, recipient_instructor_id)) STORED,
    kind varchar(32) NOT NULL,
    payload text NOT NULL,
    created_at timestamptz NOT NULL,
    read_at timestamptz,
    acknowledged_at timestamptz,
    CONSTRAINT notification_kind_known CHECK (kind IN
        ('ABSENCE', 'CANCELLATION', 'RESCHEDULE', 'MAKEUP_SCHEDULED')),
    CONSTRAINT notification_has_exactly_one_recipient CHECK (
        (recipient_student_id IS NULL) <> (recipient_instructor_id IS NULL)),
    CONSTRAINT notification_one_per_recipient UNIQUE (announcement_id, recipient_id)
);

CREATE INDEX notification_by_recipient ON notification (recipient_id, created_at DESC);

CREATE TABLE notification_delivery (
    id uuid PRIMARY KEY,
    notification_id uuid NOT NULL REFERENCES notification (id),
    channel varchar(16) NOT NULL,
    status varchar(16) NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    last_attempt_at timestamptz,
    next_attempt_at timestamptz,
    provider_message_id varchar(255),
    failure_reason text,
    CONSTRAINT notification_delivery_channel_known CHECK (channel IN ('IN_APP', 'EMAIL')),
    CONSTRAINT notification_delivery_status_known CHECK (status IN
        ('PENDING', 'SENT', 'FAILED', 'BOUNCED', 'SUPPRESSED')),
    CONSTRAINT notification_delivery_attempts_not_negative CHECK (attempts >= 0),
    CONSTRAINT notification_delivery_one_per_channel UNIQUE (notification_id, channel)
);

CREATE INDEX notification_delivery_due ON notification_delivery (status, next_attempt_at);
