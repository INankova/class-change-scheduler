CREATE TABLE suppressed_address (
    address varchar(320) PRIMARY KEY,
    reason  text NOT NULL,
    since   timestamptz NOT NULL,
    CONSTRAINT suppressed_address_is_lower_case CHECK (address = lower(address)),
    CONSTRAINT suppressed_address_is_trimmed CHECK (address = btrim(address))
);
