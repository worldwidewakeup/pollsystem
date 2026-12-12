-- V54__possible_bot_flags.sql
-- Possible bots (decided 2026-12-11). When a member pays, the card's billing
-- zip is kept on the account. If it's in a different state from the zipcode
-- they registered with, the account is flagged as a possible bot. The flag
-- changes nothing for the member: they register and vote as usual. Supers see
-- the flags in the Possible bots report.
--
-- No billing zip from Stripe (or a non-US one): no check.

ALTER TABLE users ADD COLUMN billing_zipcode VARCHAR(10);

-- One row per flagged account. The zips, states and phone are kept as they
-- were when it was flagged, so a later profile change doesn't rewrite the
-- report. Deleting the account deletes its flag.
CREATE TABLE possible_bot_flags (
    id                   BIGSERIAL PRIMARY KEY,
    user_id              BIGINT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    flagged_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    billing_zipcode      VARCHAR(10) NOT NULL,
    billing_states       VARCHAR(60) NOT NULL,
    registration_zipcode VARCHAR(10) NOT NULL,
    registration_states  VARCHAR(60) NOT NULL,
    phone                VARCHAR(30)
);

CREATE INDEX possible_bot_flags_flagged_at ON possible_bot_flags (flagged_at);
