CREATE TABLE makeup_proposal (
    id uuid PRIMARY KEY,
    announcement_id uuid NOT NULL REFERENCES change_announcement (id) ON DELETE CASCADE,
    policy_version integer NOT NULL,
    preset varchar(32) NOT NULL,
    generated_at timestamptz NOT NULL,
    CONSTRAINT makeup_proposal_preset_known CHECK (preset IN
        ('BALANCED', 'SOONEST_POSSIBLE', 'BEST_ATTENDANCE', 'FEWEST_EXTRA_TRIPS')),
    CONSTRAINT makeup_proposal_policy_is_versioned CHECK (policy_version >= 1)
);

CREATE INDEX makeup_proposal_by_announcement
    ON makeup_proposal (announcement_id, generated_at DESC);

CREATE TABLE makeup_proposal_relaxation (
    proposal_id uuid NOT NULL REFERENCES makeup_proposal (id) ON DELETE CASCADE,
    relaxation varchar(40) NOT NULL,
    PRIMARY KEY (proposal_id, relaxation),
    CONSTRAINT makeup_proposal_relaxation_known CHECK (relaxation IN
        ('LONGER_WINDOW', 'LATER_TEACHING_HOURS', 'LOWER_ATTENDANCE_FLOOR',
         'CAPACITY_FOR_THOSE_WHO_CAN_COME', 'ONLY_REQUIRED_FEATURES', 'TWO_HALF_SESSIONS'))
);

CREATE TABLE proposal_candidate (
    id uuid PRIMARY KEY,
    proposal_id uuid NOT NULL REFERENCES makeup_proposal (id) ON DELETE CASCADE,
    place integer NOT NULL,
    shown boolean NOT NULL,
    tier varchar(16) NOT NULL,
    on_date date NOT NULL,
    start_slot integer NOT NULL,
    room_id uuid REFERENCES room (id),
    second_date date,
    second_start_slot integer,
    second_room_id uuid REFERENCES room (id),
    total numeric(9,6) NOT NULL,
    CONSTRAINT proposal_candidate_tier_known CHECK (tier IN ('RECOMMENDED', 'COMPROMISE')),
    CONSTRAINT proposal_candidate_place_is_ordered CHECK (place >= 1),
    CONSTRAINT proposal_candidate_starts_on_the_grid CHECK (start_slot BETWEEN 0 AND 59),
    CONSTRAINT proposal_candidate_second_half_starts_on_the_grid CHECK (
        second_start_slot IS NULL OR second_start_slot BETWEEN 0 AND 59),
    CONSTRAINT proposal_candidate_second_half_is_whole_or_absent CHECK (
        (second_date IS NULL) = (second_start_slot IS NULL)),
    CONSTRAINT proposal_candidate_halves_fall_on_different_days CHECK (
        second_date IS NULL OR second_date <> on_date),
    CONSTRAINT proposal_candidate_total_in_range CHECK (total BETWEEN 0 AND 1),
    CONSTRAINT proposal_candidate_place_is_unique UNIQUE (proposal_id, place)
);

CREATE TABLE proposal_candidate_score (
    candidate_id uuid NOT NULL REFERENCES proposal_candidate (id) ON DELETE CASCADE,
    criterion varchar(32) NOT NULL,
    raw numeric(9,6) NOT NULL,
    weighted numeric(9,6) NOT NULL,
    PRIMARY KEY (candidate_id, criterion),
    CONSTRAINT proposal_candidate_score_criterion_known CHECK (criterion IN
        ('ATTENDANCE', 'RECENCY', 'ADJACENCY', 'TIME_OF_DAY', 'ROOM_FIT',
         'INSTRUCTOR_PREFERENCE', 'LOAD_BALANCE', 'TRAVEL')),
    CONSTRAINT proposal_candidate_score_raw_in_range CHECK (raw BETWEEN 0 AND 1),
    CONSTRAINT proposal_candidate_score_weighted_in_range CHECK (weighted BETWEEN 0 AND 1)
);
