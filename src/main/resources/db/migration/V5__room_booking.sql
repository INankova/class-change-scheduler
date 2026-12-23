CREATE TABLE room_booking (
    id        uuid PRIMARY KEY,
    room_id   uuid NOT NULL REFERENCES room (id),
    starts_at timestamptz NOT NULL,
    ends_at   timestamptz NOT NULL,
    status    varchar(16) NOT NULL,
    during    tstzrange GENERATED ALWAYS AS (tstzrange(starts_at, ends_at, '[)')) STORED,
    CONSTRAINT room_booking_status_known CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT room_booking_ends_after_it_starts CHECK (ends_at > starts_at),
    CONSTRAINT room_booking_no_overlap EXCLUDE USING gist (room_id WITH =, during WITH &&)
        WHERE (status = 'ACTIVE')
);

CREATE INDEX room_booking_by_room_and_status ON room_booking (room_id, status);
