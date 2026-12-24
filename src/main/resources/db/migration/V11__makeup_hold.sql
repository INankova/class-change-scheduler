ALTER TABLE change_announcement
    ADD COLUMN makeup_hold_until timestamptz;

ALTER TABLE change_announcement
    ADD CONSTRAINT change_announcement_hold_only_while_awaiting
        CHECK (status <> 'AWAITING_MAKEUP' OR makeup_hold_until IS NOT NULL);

CREATE INDEX change_announcement_due_holds
    ON change_announcement (makeup_hold_until)
    WHERE status = 'AWAITING_MAKEUP';
