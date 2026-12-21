-- The name the owner types when inviting staff (owner, 19 Dec 2026). Adds one column; nothing saved changes.
ALTER TABLE invites ADD COLUMN name TEXT NOT NULL DEFAULT '';
