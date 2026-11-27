CREATE TABLE edition_revisions (
  date TEXT NOT NULL,
  revision INTEGER NOT NULL CHECK (revision > 0),
  document TEXT NOT NULL CHECK (
    json_valid(document)
    AND json_extract(document, '$.date') IS date
    AND coalesce(json_extract(document, '$.revision'), 1) IS revision
  ),
  release_at INTEGER NOT NULL,
  published INTEGER NOT NULL DEFAULT 0 CHECK (published IN (0, 1)),
  PRIMARY KEY (date, revision)
);

INSERT INTO edition_revisions (date, revision, document, release_at)
SELECT date, coalesce(json_extract(document, '$.revision'), 1), document, unixepoch(date)
FROM editions;

DROP TABLE editions;
ALTER TABLE edition_revisions RENAME TO editions;

CREATE INDEX pending_editions ON editions (release_at) WHERE published = 0;

CREATE TABLE publication_state (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  archive TEXT NOT NULL DEFAULT '{"latest":null,"editions":{}}',
  manifest TEXT NOT NULL DEFAULT '{}',
  lease TEXT,
  lease_until INTEGER NOT NULL DEFAULT 0
);

INSERT INTO publication_state (id) VALUES (1);
