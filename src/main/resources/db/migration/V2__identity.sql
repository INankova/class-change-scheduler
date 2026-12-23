CREATE TABLE instructor (
    id                      uuid PRIMARY KEY,
    email                   varchar(255) NOT NULL,
    max_daily_contact_hours integer NOT NULL,
    CONSTRAINT instructor_email_unique UNIQUE (email),
    CONSTRAINT instructor_contact_hours_sane CHECK (max_daily_contact_hours BETWEEN 1 AND 12)
);

CREATE TABLE student (
    id    uuid PRIMARY KEY,
    email varchar(255) NOT NULL,
    CONSTRAINT student_email_unique UNIQUE (email)
);

CREATE TABLE student_group (
    id           uuid PRIMARY KEY,
    code         varchar(255) NOT NULL,
    term_id      uuid NOT NULL,
    nominal_size integer NOT NULL,
    CONSTRAINT student_group_code_unique UNIQUE (term_id, code),
    CONSTRAINT student_group_nominal_size_positive CHECK (nominal_size > 0)
);

CREATE TABLE group_membership (
    id         uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES student (id),
    group_id   uuid NOT NULL REFERENCES student_group (id),
    valid_from date NOT NULL,
    valid_to   date,
    CONSTRAINT group_membership_unique UNIQUE (student_id, group_id, valid_from),
    CONSTRAINT group_membership_range_ordered CHECK (valid_to IS NULL OR valid_to >= valid_from)
);

CREATE INDEX group_membership_by_group_and_validity
    ON group_membership (group_id, valid_from, valid_to);
