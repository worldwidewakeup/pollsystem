-- V51__ballot_measure_type_name.sql
-- Poll type 3 is called "Ballot Measure" (decided 2026-12-05), no longer
-- "Referendum/Ballot Measure": a separate Referendum type is planned (phase 2),
-- and the app now tells the types apart by their number (poll_type 1/2/3), not
-- by name. Only the name changes; every ballot measure keeps its type.
UPDATE poll_types SET name = 'Ballot Measure' WHERE id = 3 AND name = 'Referendum/Ballot Measure';
