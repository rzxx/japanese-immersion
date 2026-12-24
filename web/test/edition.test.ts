import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { connectionLanguage, localize, readEdition, readingHeading } from '../src/edition.ts'
import { readArchive } from '../src/feed.ts'

const sample = JSON.parse(readFileSync(new URL('../../infra/test/fixtures/sample-edition.json', import.meta.url), 'utf8'))

test('preserves entry words and the exact Japanese spans described by each connection fragment', () => {
  const { sentences: [sentence] } = readEdition(sample)
  const [connection] = sentence.connections
  assert.deepEqual(connection.entries, [1, 0, 2])
  const [particle] = connection.fragments
  assert.equal(localize(particle.text, 'en'), 'This particle')
  assert.deepEqual(particle.parts.map((index) => sentence.parts[index].text), ['を'])
  assert.equal(connectionLanguage(connection, 'ru'), 'ru')
  assert.equal(connectionLanguage({ ...connection, fragments: [...connection.fragments, { text: 'English only', parts: [] }] }, 'ru'), 'en')
  const heading = readingHeading('2000-01-14')
  assert.equal(heading.parts[1].lookup?.reading, 'じゅうよっか')
  assert.deepEqual(heading.connections[0].fragments[2].parts, [0, 1])
})

test('accepts earlier editions without study details and checks archive date and revision paths', () => {
  const legacy = structuredClone(sample)
  delete legacy.revision
  delete legacy.kanji.study
  delete legacy.sentences[0].parts[0].lookup
  legacy.sentences[0].parts[0].clues = [{ heading: '水（みず）' }]
  const edition = readEdition(legacy)
  assert.equal(edition.revision, 1)
  assert.equal(edition.kanji.study, undefined)
  assert.equal(edition.sentences[0].parts[0].lookup?.reading, 'みず')
  const archive = { latest: edition.date, editions: { [edition.date]: `/editions/${edition.date}.r2.json` } }
  assert.deepEqual(readArchive(archive), archive)
  assert.throws(() => readArchive({ ...archive, latest: '2000-02-31' }))
  assert.throws(() => readArchive({ ...archive, editions: { [edition.date]: 'https://other.invalid/file' } }))
})
