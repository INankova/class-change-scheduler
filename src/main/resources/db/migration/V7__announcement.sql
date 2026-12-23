CREATE TABLE change_announcement (
    id uuid PRIMARY KEY,
    type varchar(32) NOT NULL,
    session_id uuid NOT NULL REFERENCES class_session (id),
    actor_instructor_id uuid NOT NULL,
    reason varchar(64) NOT NULL,
    instructor_message text,
    created_at timestamptz NOT NULL,
    notified_at timestamptz,
    undo_deadline timestamptz,
    status varchar(16) NOT NULL,
    affected_student_count integer NOT NULL,
    cover_instructor_id uuid,
    new_starts_at timestamptz,
    new_room_id uuid REFERENCES room (id),
    origin_session_id uuid REFERENCES class_session (id),
    CONSTRAINT change_announcement_type_known CHECK (type IN
        ('ABSENCE', 'CANCELLATION', 'RESCHEDULE', 'MAKEUP_SCHEDULED')),
    CONSTRAINT change_announcement_status_known CHECK (status IN
        ('DRAFT', 'AWAITING_MAKEUP', 'NOTIFIED', 'WITHDRAWN')),
    CONSTRAINT change_announcement_reaches_somebody CHECK (affected_student_count > 0),
    CONSTRAINT change_announcement_notification_time_matches_status CHECK (
        (status IN ('DRAFT', 'AWAITING_MAKEUP')) = (notified_at IS NULL)),
    CONSTRAINT change_announcement_undo_follows_notification CHECK (
        (undo_deadline IS NULL) = (notified_at IS NULL)),
    CONSTRAINT change_announcement_reschedule_has_a_new_time CHECK (
        type <> 'RESCHEDULE' OR new_starts_at IS NOT NULL),
    CONSTRAINT change_announcement_makeup_has_an_origin CHECK (
        type <> 'MAKEUP_SCHEDULED' OR origin_session_id IS NOT NULL)
);

CREATE INDEX change_announcement_by_session ON change_announcement (session_id, created_at);
CREATE INDEX change_announcement_by_actor ON change_announcement (actor_instructor_id, created_at);
