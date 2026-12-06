-- Untick every Emails box on one creator's Creator dashboard.
-- Since V53 (2026-12-06) a box is ticked only if the poll has a
-- poll_email_optins row, so unticking means deleting those rows.
-- Set the creator's email below. Drop the JOIN and WHERE lines for every creator.
DELETE FROM poll_email_optins o
USING (
    SELECT 'QUESTIONNAIRE' AS poll_type, id, creator_id FROM questionnaires
    UNION ALL
    SELECT 'ELECTION', id, creator_id FROM elections
    UNION ALL
    SELECT 'BALLOT_MEASURE', id, creator_id FROM ballot_measures
) k
JOIN users u ON u.id = k.creator_id
WHERE o.poll_type = k.poll_type AND o.poll_id = k.id
  AND u.email = 'content-super@test.local';
