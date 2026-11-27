import { readFileSync, readdirSync } from "node:fs";
import { pathToFileURL } from "node:url";

const contentDirectory = new URL("../../content/", import.meta.url);
const word = /[\p{L}\p{N}]/u;
const navigation = /(?:^|[.!?]\s+)(?:please\s+)?(?:follow|(?:go|jump)\s+to|look\s+at|tap|click)\b/i;

function expect(condition, path, message) {
  if (!condition) throw new Error(`${path}: ${message}`);
}

function hasText(value) {
  return typeof value === "string" && value.trim().length > 0;
}

function normalized(value) {
  return (value.toLowerCase().match(/[\p{L}\p{N}]+/gu) ?? []).join(" ");
}

function includesPhrase(text, phrase) {
  return phrase !== "" && ` ${text} `.includes(` ${phrase} `);
}

function revealsTranslation(text, translation) {
  const answer = normalized(translation);
  return text === answer || (answer.split(" ").length >= 3 && includesPhrase(text, answer));
}

function validateConnection(connection, parts, translation, path) {
  expect(Array.isArray(connection) && connection.length > 0, path, "expected clue fragments");
  const marked = new Set();
  let roles = 0;

  for (const [index, fragment] of connection.entries()) {
    const at = `${path}, fragment ${index + 1}`;
    if (typeof fragment === "string") continue;
    expect(hasText(fragment?.text), at, "the marked role needs an explanation");
    const spans = fragment.parts;
    expect(Array.isArray(spans) && spans.length > 0, at, "the color must point to a Japanese span");
    for (const part of spans) {
      expect(Number.isInteger(part) && part >= 0 && part < parts.length, at, "invalid part index");
      expect(!marked.has(part), at, "a part may have only one color in a clue");
      marked.add(part);
    }
    const entry = fragment.entry ?? (spans.length === 1 ? spans[0] : undefined);
    expect(
      spans.includes(entry) && parts[entry]?.lookup,
      at,
      "select a tappable entry within the span",
    );
    roles++;
  }

  expect(roles >= 2, path, "a connection needs two or more distinct marked roles");
  const body = connection
    .map((fragment) => (typeof fragment === "string" ? fragment : fragment.text))
    .join("")
    .trim();
  expect(
    !navigation.test(body),
    path,
    "explain a relationship between the marked spans. The clue contains a navigation instruction",
  );

  const clue = normalized(body);
  expect(
    !revealsTranslation(clue, translation),
    path,
    "the full English sentence belongs in translation",
  );
  for (const part of parts) {
    if (!part.lookup) continue;
    const gloss = normalized(part.lookup.meaning.split(/[.·;]/u)[0]);
    expect(
      gloss.split(" ").length < 2 || !includesPhrase(clue, gloss),
      path,
      `the clue reveals the dictionary meaning of ${part.text}`,
    );
  }
}

export function validateEdition(edition, path) {
  const date = edition?.date;
  const parsed = typeof date === "string" ? new Date(`${date}T00:00:00Z`) : new Date(NaN);
  expect(
    /^\d{4}-\d{2}-\d{2}$/.test(date) &&
      !Number.isNaN(parsed.getTime()) &&
      parsed.toISOString().startsWith(date),
    path,
    "expected a valid edition date",
  );
  expect(
    Number.isInteger(edition.revision) && edition.revision >= 1,
    path,
    "expected a positive revision",
  );
  const kanji = edition.kanji;
  expect(/^\p{Unified_Ideograph}$/u.test(kanji?.character), path, "expected one daily kanji");
  const study = kanji.study;
  expect(hasText(study?.meaning), path, "give the kanji a short meaning");
  expect(Number.isInteger(study.strokes) && study.strokes > 0, path, "expected a stroke count");
  for (const type of ["kun", "on"]) {
    expect(
      Array.isArray(study[type]) && study[type].every(hasText),
      path,
      `expected a list of Japanese ${type} readings`,
    );
  }
  expect(study.kun.length + study.on.length > 0, path, "expected at least one Japanese reading");
  const examples = kanji.examples;
  expect(
    Array.isArray(examples) &&
      examples.length > 0 &&
      examples.every(
        (example) =>
          hasText(example?.word) &&
          example.word.includes(kanji.character) &&
          hasText(example.reading) &&
          hasText(example.meaning) &&
          (example.type === "kun" || example.type === "on") &&
          study[example.type].length > 0,
      ),
    path,
    "expected example words containing the kanji, grouped by reading type",
  );
  for (const type of ["kun", "on"]) {
    expect(
      study[type].length === 0 || examples.some((example) => example.type === type),
      path,
      `expected an example for ${type} readings`,
    );
  }
  expect(
    Array.isArray(edition.sentences) && edition.sentences.length > 0,
    path,
    "expected at least one sentence",
  );

  for (const [index, sentence] of edition.sentences.entries()) {
    validatePassage(sentence, `${path}, sentence ${index + 1}`);
  }
}

function validatePassage(sentence, at) {
  expect(hasText(sentence?.translation), at, "expected a separate sentence translation");
  const parts = sentence.parts;
  expect(Array.isArray(parts) && parts.length > 0, at, "expected Japanese parts in reading order");
  const wordCount = parts.filter((part) => word.test(part?.text ?? "")).length;
  for (const [offset, part] of parts.entries()) {
    const partPath = `${at}, part ${offset + 1}`;
    expect(
      typeof part?.text === "string" && part.text.length > 0,
      partPath,
      "expected Japanese text",
    );
    expect(!("clues" in part), partPath, "use a dictionary lookup and sentence-level connections");
    if (word.test(part.text) || part.lookup !== undefined) {
      expect(hasText(part.lookup?.meaning), partPath, "expected a first-tap dictionary meaning");
      expect(
        part.lookup.reading === undefined || hasText(part.lookup.reading),
        partPath,
        "invalid reading",
      );
      expect(
        wordCount <= 1 ||
          !revealsTranslation(normalized(part.lookup.meaning), sentence.translation),
        partPath,
        "the full English sentence belongs in translation",
      );
    }
  }
  const connections = sentence.connections ?? [];
  expect(Array.isArray(connections), at, "expected a list of connections");
  for (const [offset, connection] of connections.entries()) {
    validateConnection(connection, parts, sentence.translation, `${at}, connection ${offset + 1}`);
  }
}

export function readEditions() {
  const files = readdirSync(contentDirectory, { withFileTypes: true })
    .filter((entry) => entry.isFile() && entry.name.endsWith(".json"))
    .map((entry) => entry.name)
    .sort();
  expect(files.length > 0, "content", "expected an edition file");
  return files.map((file) => {
    const edition = JSON.parse(readFileSync(new URL(file, contentDirectory), "utf8"));
    validateEdition(edition, file);
    expect(file === `${edition.date}.json`, file, `rename the edition to ${edition.date}.json`);
    return edition;
  });
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  console.log(`Validated ${readEditions().length} edition file(s).`);
}
