CREATE TABLE building (
    id   uuid PRIMARY KEY,
    code varchar(32) NOT NULL,
    CONSTRAINT building_code_unique UNIQUE (code)
);

CREATE TABLE room (
    id          uuid PRIMARY KEY,
    code        varchar(32) NOT NULL,
    building_id uuid NOT NULL REFERENCES building (id),
    capacity    integer NOT NULL,
    CONSTRAINT room_code_unique UNIQUE (building_id, code),
    CONSTRAINT room_capacity_positive CHECK (capacity > 0)
);

CREATE TABLE room_feature (
    room_id uuid NOT NULL REFERENCES room (id),
    feature varchar(32) NOT NULL,
    PRIMARY KEY (room_id, feature),
    CONSTRAINT room_feature_known CHECK (feature IN
        ('LAB', 'PROJECTOR', 'LECTURE_CAPTURE', 'ACCESSIBLE', 'WHITEBOARD_WALL'))
);

CREATE TABLE building_travel (
    id               uuid PRIMARY KEY,
    from_building_id uuid NOT NULL REFERENCES building (id),
    to_building_id   uuid NOT NULL REFERENCES building (id),
    minutes          integer NOT NULL,
    CONSTRAINT building_travel_unique UNIQUE (from_building_id, to_building_id),
    CONSTRAINT building_travel_minutes_not_negative CHECK (minutes >= 0)
);

CREATE INDEX room_by_capacity ON room (capacity);
