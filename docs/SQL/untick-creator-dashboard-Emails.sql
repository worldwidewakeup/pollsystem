INSERT INTO poll_email_mutes (poll_type, poll_id)
SELECT k.poll_type, k.id
FROM (
    SELECT 'QUESTIONNAIRE' AS poll_type, id, creator_id FROM questionnaires
    UNION ALL
    SELECT 'ELECTION', id, creator_id FROM elections
    UNION ALL
    SELECT 'BALLOT_MEASURE', id, creator_id FROM ballot_measures
) k
JOIN users u ON u.id = k.creator_id
WHERE u.email = 'content-super@test.local'
ON CONFLICT (poll_type, poll_id) DO NOTHING;

