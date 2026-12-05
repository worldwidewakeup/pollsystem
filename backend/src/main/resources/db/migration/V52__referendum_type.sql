-- V52__referendum_type.sql
-- Referendum (phase 2, decided 2026-12-05): a ballot measure with its own area
-- (nationwide, or one or more states or counties), voted on by itself by people
-- inside that area, with no election. Stored as a ballot measure of poll type 4,
-- so search, results, maps, History and Manage Polls treat it as one.
--
-- A referendum can be copied onto an election: the copy is an ordinary ballot
-- measure (type 3, a draft with 0 votes) that remembers its referendum
-- (copied_from_id). The two are separate polls with separate votes; a
-- referendum is copied at most once per election.

INSERT INTO poll_types (id, poll_type, name, template_json)
SELECT 4, 4, 'Referendum', template_json FROM poll_types WHERE id = 3
ON CONFLICT (id) DO NOTHING;
SELECT setval(pg_get_serial_sequence('poll_types', 'id'), GREATEST((SELECT max(id) FROM poll_types), 4));

ALTER TABLE ballot_measures ALTER COLUMN election_id DROP NOT NULL;
-- A referendum has no election; every other ballot measure has one.
ALTER TABLE ballot_measures ADD CONSTRAINT ballot_measures_election_by_type
    CHECK ((poll_type_id = 4) = (election_id IS NULL));

ALTER TABLE ballot_measures ADD COLUMN copied_from_id BIGINT REFERENCES ballot_measures(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX uq_ballot_measures_copy_per_election
    ON ballot_measures(copied_from_id, election_id) WHERE copied_from_id IS NOT NULL;
