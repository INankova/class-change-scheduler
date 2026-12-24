ALTER TABLE term
    ADD COLUMN teaching_from time,
    ADD COLUMN teaching_to   time;

UPDATE term SET teaching_from = TIME '08:00', teaching_to = TIME '20:00';

ALTER TABLE term
    ALTER COLUMN teaching_from SET NOT NULL,
    ALTER COLUMN teaching_to SET NOT NULL,
    ADD CONSTRAINT term_teaching_hours_ordered CHECK (teaching_to > teaching_from),
    ADD CONSTRAINT term_teaching_hours_within_the_grid
        CHECK (teaching_from >= TIME '07:00' AND teaching_to <= TIME '22:00'),
    ADD CONSTRAINT term_teaching_hours_on_the_grid
        CHECK (EXTRACT(MINUTE FROM teaching_from)::int % 15 = 0
           AND EXTRACT(SECOND FROM teaching_from) = 0
           AND EXTRACT(MINUTE FROM teaching_to)::int % 15 = 0
           AND EXTRACT(SECOND FROM teaching_to) = 0);

CREATE TABLE term_period_start (
    term_id   uuid NOT NULL REFERENCES term (id),
    starts_at time NOT NULL,
    PRIMARY KEY (term_id, starts_at),
    CONSTRAINT term_period_start_on_the_grid
        CHECK (EXTRACT(MINUTE FROM starts_at)::int % 15 = 0
           AND EXTRACT(SECOND FROM starts_at) = 0)
);
