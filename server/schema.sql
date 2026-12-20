-- One row per player, build, level bracket, mine and prestige, with running totals. Without rowid, so a report costs one write.
CREATE TABLE IF NOT EXISTS runs (
  player TEXT NOT NULL, build TEXT NOT NULL, lvl INTEGER NOT NULL, mine TEXT NOT NULL, prestige INTEGER NOT NULL,
  secs REAL NOT NULL, blocks REAL NOT NULL, xp REAL NOT NULL, shards REAL NOT NULL, gems REAL NOT NULL,
  src TEXT NOT NULL, updated INTEGER NOT NULL,
  PRIMARY KEY (player, build, lvl, mine, prestige)
) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS summary (id INTEGER PRIMARY KEY, at INTEGER NOT NULL, rows INTEGER NOT NULL, json TEXT NOT NULL);
-- Only players who chose to show their name.
CREATE TABLE IF NOT EXISTS names (player TEXT PRIMARY KEY, name TEXT NOT NULL, updated INTEGER NOT NULL) WITHOUT ROWID;
-- What the pickaxes of players who share it look like, by account. The list the mod reads is row 2 of summary.
CREATE TABLE IF NOT EXISTS looks (player TEXT PRIMARY KEY, look TEXT NOT NULL, updated INTEGER NOT NULL) WITHOUT ROWID;
