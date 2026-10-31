ALTER TABLE availability_day
    ADD COLUMN early_unavailable BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN evening_unavailable BOOLEAN NOT NULL DEFAULT FALSE;
