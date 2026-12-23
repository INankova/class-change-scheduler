CREATE TABLE term (
    id         uuid PRIMARY KEY,
    name       varchar(255) NOT NULL,
    zone_id    varchar(64) NOT NULL,
    start_date date NOT NULL,
    end_date   date NOT NULL,
    CONSTRAINT term_dates_ordered CHECK (end_date >= start_date)
);

CREATE TABLE academic_calendar (
    id            uuid PRIMARY KEY,
    term_id       uuid NOT NULL REFERENCES term (id),
    calendar_date date NOT NULL,
    kind          varchar(32) NOT NULL,
    CONSTRAINT academic_calendar_one_row_per_day UNIQUE (term_id, calendar_date),
    CONSTRAINT academic_calendar_kind_known
        CHECK (kind IN ('TEACHING', 'HOLIDAY', 'CLOSURE', 'EXAM_PERIOD'))
);
