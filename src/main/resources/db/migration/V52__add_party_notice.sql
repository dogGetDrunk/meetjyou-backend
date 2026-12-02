-- Party notice (one per party, host-written). The plan memo stays owner-private.
ALTER TABLE party ADD COLUMN notice TEXT NULL;
