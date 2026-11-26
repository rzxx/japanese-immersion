CREATE TABLE editions (
  date TEXT PRIMARY KEY NOT NULL,
  document TEXT NOT NULL CHECK (json_valid(document) AND json_extract(document, '$.date') IS date)
);
