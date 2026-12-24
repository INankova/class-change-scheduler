CREATE TABLE instructor_preference (
    id              uuid PRIMARY KEY,
    instructor_id   uuid NOT NULL,
    day_of_week     varchar(9) NOT NULL,
    from_local_time time NOT NULL,
    to_local_time   time NOT NULL,
    kind            varchar(9) NOT NULL,
    CONSTRAINT instructor_preference_kind_known
        CHECK (kind IN ('PREFERRED', 'AVOID')),
    CONSTRAINT instructor_preference_day_known
        CHECK (day_of_week IN ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY',
                               'SATURDAY', 'SUNDAY')),
    CONSTRAINT instructor_preference_ordered
        CHECK (to_local_time > from_local_time),
    CONSTRAINT instructor_preference_on_the_grid
        CHECK (EXTRACT(MINUTE FROM from_local_time)::int % 15 = 0
           AND EXTRACT(SECOND FROM from_local_time) = 0
           AND EXTRACT(MINUTE FROM to_local_time)::int % 15 = 0
           AND EXTRACT(SECOND FROM to_local_time) = 0)
);

CREATE INDEX instructor_preference_by_instructor
    ON instructor_preference (instructor_id, day_of_week);
