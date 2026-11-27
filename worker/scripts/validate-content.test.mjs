import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { validateEdition } from "./validate-content.mjs";

const sample = JSON.parse(
  readFileSync(new URL("../../content/2026-11-26.json", import.meta.url), "utf8"),
);

test("structural clues and ordinary dictionary meanings pass", () => {
  assert.doesNotThrow(() => validateEdition(sample, "sample"));
});

test("rejects a direction that adds no relationship", () => {
  const edition = structuredClone(sample);
  edition.sentences[0].connections[0].push(
    " Follow the sentence to ",
    { text: "the verb after the quote", parts: [9] },
    ".",
  );
  assert.throws(() => validateEdition(edition, "sample"), /explain a relationship/);
});

test("rejects giving away the verb meaning in the particle clue", () => {
  const edition = structuredClone(sample);
  const clause = edition.sentences[0].connections[2];
  clause.find((fragment) => fragment.parts?.includes(6)).text.en = "the action to fix it";
  assert.throws(
    () => validateEdition(edition, "sample"),
    /reveals the dictionary meaning of 直して/,
  );
});

test("keeps the sentence translation out of a word lookup and a connection", () => {
  const edition = structuredClone(sample);
  const sentence = edition.sentences[0];
  const lookup = sentence.parts[0].lookup;
  const meaning = lookup.meaning;
  lookup.meaning = sentence.translation;
  assert.throws(
    () => validateEdition(edition, "sample"),
    /full English sentence belongs in translation/,
  );
  lookup.meaning = meaning;
  sentence.connections[0].push(` ${sentence.translation.en}`);
  assert.throws(
    () => validateEdition(edition, "sample"),
    /full English sentence belongs in translation/,
  );
});

test("checks Russian for spoilers and rejects half-translated relationship clues", () => {
  const edition = structuredClone(sample);
  const sentence = edition.sentences[0];
  const lookup = sentence.parts[0].lookup;
  const meaning = lookup.meaning.ru;
  lookup.meaning.ru = sentence.translation.ru;
  assert.throws(
    () => validateEdition(edition, "sample"),
    /full Russian sentence belongs in translation/,
  );
  lookup.meaning.ru = meaning;
  delete sentence.connections[0][1].text.ru;
  assert.throws(() => validateEdition(edition, "sample"), /complete the Russian relationship clue/);
});

test("keeps each color bound to a distinct real span", () => {
  const edition = structuredClone(sample);
  const role = edition.sentences[0].connections[0][0];
  role.parts = [99];
  assert.throws(() => validateEdition(edition, "sample"), /invalid part index/);
  role.parts = [0];
  assert.throws(() => validateEdition(edition, "sample"), /only one color/);
});

test("keeps kana-only words tappable", () => {
  const edition = structuredClone(sample);
  delete edition.sentences[0].parts[3].lookup;
  assert.throws(() => validateEdition(edition, "sample"), /first-tap dictionary meaning/);
});

test("requires kanji examples for each listed type of reading", () => {
  const edition = structuredClone(sample);
  edition.kanji.examples = edition.kanji.examples.filter((example) => example.type === "kun");
  assert.throws(() => validateEdition(edition, "sample"), /expected an example for on readings/);
  edition.kanji.study.on = [];
  assert.doesNotThrow(() => validateEdition(edition, "sample"));
});

test("a single-word sentence can have its ordinary dictionary meaning", () => {
  const edition = structuredClone(sample);
  edition.sentences = [
    {
      parts: [{ text: "ありがとう", lookup: { meaning: "Thank you." } }, { text: "。" }],
      translation: "Thank you.",
    },
  ];
  assert.doesNotThrow(() => validateEdition(edition, "sample"));
});
