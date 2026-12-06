-- V53__poll_email_optins.sql
-- The Creator dashboard's Emails box now starts unticked (2026-12-06): a
-- poll's milestone emails (V31) are sent only if its creator ticks the box.
-- So the table records the opposite of V32's: a row here = emails on; no row
-- = off (the default for new polls).
--
-- Every existing poll keeps its current setting: each poll without a
-- poll_email_mutes row (emails on today) gets a row here.
--
-- poll_email_mutes is left in place, unused, so a backend still running the
-- old code during a rolling deploy doesn't fail. A later migration drops it.

CREATE TABLE poll_email_optins (
    id         BIGSERIAL PRIMARY KEY,
    poll_type  VARCHAR(20) NOT NULL CHECK (poll_type IN ('ELECTION','QUESTIONNAIRE','BALLOT_MEASURE')),
    poll_id    BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (poll_type, poll_id)
);

INSERT INTO poll_email_optins (poll_type, poll_id)
SELECT k.poll_type, k.id
FROM (
    SELECT 'QUESTIONNAIRE' AS poll_type, id FROM questionnaires
    UNION ALL
    SELECT 'ELECTION', id FROM elections
    UNION ALL
    SELECT 'BALLOT_MEASURE', id FROM ballot_measures
) k
WHERE NOT EXISTS (
    SELECT 1 FROM poll_email_mutes m WHERE m.poll_type = k.poll_type AND m.poll_id = k.id
);
