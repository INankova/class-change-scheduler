ALTER TABLE makeup_proposal
    ADD COLUMN confirmed_candidate_id uuid REFERENCES proposal_candidate (id),
    ADD COLUMN makeup_session_id uuid REFERENCES class_session (id),
    ADD COLUMN confirmed_at timestamptz,
    ADD CONSTRAINT makeup_proposal_confirmation_is_whole_or_absent CHECK (
        num_nulls(confirmed_candidate_id, makeup_session_id, confirmed_at) IN (0, 3));

CREATE UNIQUE INDEX makeup_proposal_one_confirmation_per_announcement
    ON makeup_proposal (announcement_id)
    WHERE confirmed_candidate_id IS NOT NULL;

ALTER TABLE room_booking
    ADD COLUMN session_id uuid REFERENCES class_session (id);

CREATE INDEX room_booking_by_session ON room_booking (session_id)
    WHERE session_id IS NOT NULL;
