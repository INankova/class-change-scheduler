CREATE TABLE unavailability (
    id           uuid PRIMARY KEY,
    subject_type varchar(16) NOT NULL,
    subject_id   uuid NOT NULL,
    starts_at    timestamptz NOT NULL,
    ends_at      timestamptz NOT NULL,
    reason       varchar(255),
    during       tstzrange GENERATED ALWAYS AS (tstzrange(starts_at, ends_at, '[)')) STORED,
    CONSTRAINT unavailability_subject_known
        CHECK (subject_type IN ('INSTRUCTOR', 'GROUP', 'ROOM')),
    CONSTRAINT unavailability_ends_after_it_starts CHECK (ends_at > starts_at)
);

CREATE INDEX unavailability_by_subject
    ON unavailability USING gist (subject_type, subject_id, during);
