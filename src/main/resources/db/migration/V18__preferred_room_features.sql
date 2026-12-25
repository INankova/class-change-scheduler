CREATE TABLE class_series_preferred_feature (
    series_id uuid NOT NULL REFERENCES class_series (id),
    feature   varchar(32) NOT NULL,
    PRIMARY KEY (series_id, feature),
    CONSTRAINT class_series_preferred_feature_known CHECK (feature IN
        ('LAB', 'PROJECTOR', 'LECTURE_CAPTURE', 'ACCESSIBLE', 'WHITEBOARD_WALL'))
);
