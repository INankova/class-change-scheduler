CREATE TABLE announcement_journal (
    id                   uuid PRIMARY KEY,
    announcement_id      uuid NOT NULL,
    actor_instructor_id  uuid NOT NULL,
    session_id           uuid NOT NULL,
    change_type          varchar(32) NOT NULL,
    recorded_at          timestamptz NOT NULL,
    student_count        integer NOT NULL,
    group_count          integer NOT NULL,
    notification_count   integer NOT NULL,
    student_ids          uuid[] NOT NULL,
    CONSTRAINT announcement_journal_counts_are_not_negative
        CHECK (student_count >= 0 AND group_count >= 0 AND notification_count >= 0)
);

CREATE INDEX announcement_journal_by_actor
    ON announcement_journal (actor_instructor_id, recorded_at DESC);

CREATE FUNCTION announcement_journal_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'the announcement journal is append-only: % is not allowed', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER announcement_journal_stays_as_written
    BEFORE UPDATE OR DELETE ON announcement_journal
    FOR EACH ROW EXECUTE FUNCTION announcement_journal_is_append_only();
