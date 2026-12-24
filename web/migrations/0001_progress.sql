CREATE TABLE completions (
  key_hash TEXT NOT NULL,
  edition_date TEXT NOT NULL,
  PRIMARY KEY (key_hash, edition_date)
) WITHOUT ROWID;
