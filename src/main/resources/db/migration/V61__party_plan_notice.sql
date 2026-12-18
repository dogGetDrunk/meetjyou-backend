-- The party notice belongs to the party's own plan (83rd weekly meeting, item 10): it is shown inside the
-- plan, so a party without a plan has no notice, and unlinking or replacing the plan removes it.
-- Production had no stored notice (checked 2026-12-18), so nothing is copied over.
-- party.notice (V52) is no longer mapped but stays (expand step), so an image rolled back to the previous
-- release still finds its column. A later contract migration drops it.
ALTER TABLE party_plan ADD COLUMN notice TEXT NULL;
