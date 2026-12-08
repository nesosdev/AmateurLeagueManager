ALTER TABLE leagues ADD COLUMN invite_only BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE leagues ADD COLUMN invite_code VARCHAR(40) DEFAULT RANDOM_UUID() NOT NULL;
UPDATE leagues SET invite_code = RANDOM_UUID();
ALTER TABLE leagues ADD CONSTRAINT uq_leagues_invite_code UNIQUE (invite_code);
