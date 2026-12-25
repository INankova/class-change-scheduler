ALTER TABLE student
    ADD COLUMN display_name varchar(128);

UPDATE student SET display_name = split_part(email, '@', 1) WHERE display_name IS NULL;

ALTER TABLE student
    ALTER COLUMN display_name SET NOT NULL;
