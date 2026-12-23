CREATE TABLE course (
    id    uuid PRIMARY KEY,
    code  varchar(32) NOT NULL,
    title varchar(255) NOT NULL,
    CONSTRAINT course_code_unique UNIQUE (code)
);

CREATE TABLE class_series (
    id               uuid PRIMARY KEY,
    course_id        uuid NOT NULL REFERENCES course (id),
    instructor_id    uuid NOT NULL,
    term_id          uuid NOT NULL REFERENCES term (id),
    day_of_week      varchar(16) NOT NULL,
    local_start_time time NOT NULL,
    duration_minutes integer NOT NULL,
    default_room_id  uuid REFERENCES room (id),
    CONSTRAINT class_series_duration_positive CHECK (duration_minutes > 0),
    CONSTRAINT class_series_day_known CHECK (day_of_week IN
        ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'))
);

CREATE TABLE class_series_group (
    series_id uuid NOT NULL REFERENCES class_series (id),
    group_id  uuid NOT NULL,
    PRIMARY KEY (series_id, group_id)
);

CREATE TABLE class_series_feature (
    series_id uuid NOT NULL REFERENCES class_series (id),
    feature   varchar(32) NOT NULL,
    PRIMARY KEY (series_id, feature),
    CONSTRAINT class_series_feature_known CHECK (feature IN
        ('LAB', 'PROJECTOR', 'LECTURE_CAPTURE', 'ACCESSIBLE', 'WHITEBOARD_WALL'))
);

CREATE TABLE class_session (
    id                uuid PRIMARY KEY,
    series_id         uuid NOT NULL REFERENCES class_series (id),
    instructor_id     uuid NOT NULL,
    starts_at         timestamptz NOT NULL,
    ends_at           timestamptz NOT NULL,
    local_date        date NOT NULL,
    local_start_time  time NOT NULL,
    zone_id           varchar(64) NOT NULL,
    room_booking_id   uuid REFERENCES room_booking (id),
    status            varchar(16) NOT NULL,
    origin_session_id uuid REFERENCES class_session (id),
    version           bigint NOT NULL DEFAULT 0,
    during            tstzrange GENERATED ALWAYS AS (tstzrange(starts_at, ends_at, '[)')) STORED,
    CONSTRAINT class_session_ends_after_it_starts CHECK (ends_at > starts_at),
    CONSTRAINT class_session_status_known CHECK (status IN
        ('SCHEDULED', 'CANCELLED', 'RESCHEDULED', 'MAKEUP', 'COMPLETED')),
    CONSTRAINT instructor_no_overlap EXCLUDE USING gist (instructor_id WITH =, during WITH &&)
        WHERE (status IN ('SCHEDULED', 'MAKEUP'))
);

CREATE INDEX class_session_by_series_and_date ON class_session (series_id, local_date);
CREATE INDEX class_session_by_instructor_and_date ON class_session (instructor_id, local_date);
