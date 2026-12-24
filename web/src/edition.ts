import { uiLabels } from './uiText.ts'

export type Language = 'en' | 'ru'
export type Localized = string | { en: string; ru?: string }
export type Lookup = { reading: string; meaning: Localized }
export type Part = { text: string; lookup?: Lookup }
export type Fragment = { text: Localized; parts: number[]; entry?: number }
export type Connection = { fragments: Fragment[]; entries: number[] }
export type Passage = { parts: Part[]; connections: Connection[]; translation: Localized }
export type Kanji = {
  character: string
  study?: { meaning: Localized; kun: string[]; on: string[]; strokes: number }
  examples: { word: string; reading: string; meaning: Localized; type?: 'kun' | 'on' }[]
}
export type Edition = { date: string; revision: number; sentences: Passage[]; kanji: Kanji }

export function localize(value: Localized, language: Language): string {
  return typeof value === 'string' ? value : value[language] || value.en
}

export function isEditionDate(value: unknown): value is string {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const date = new Date(value)
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value
}

function invalid(): never {
  throw new Error('Invalid edition document')
}

function object(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) invalid()
  return value as Record<string, unknown>
}

function array(value: unknown): unknown[] {
  if (!Array.isArray(value)) invalid()
  return value
}

function string(value: unknown): string {
  if (typeof value !== 'string') invalid()
  return value
}

function positiveInteger(value: unknown): number {
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 1) invalid()
  return value
}

function localized(value: unknown): Localized {
  if (typeof value === 'string') return value
  const { en, ru } = object(value)
  return { en: string(en), ru: typeof ru === 'string' ? ru : undefined }
}

function readPart(value: unknown): Part {
  const part = object(value)
  const text = string(part.text)
  if (!text) invalid()
  if (part.lookup) {
    const { reading = '', meaning } = object(part.lookup)
    return { text, lookup: { reading: string(reading), meaning: localized(meaning) } }
  }
  // The original edition format offered a heading-only lookup for some words.
  if (Array.isArray(part.clues) && part.clues[0]) {
    const heading = object(part.clues[0]).heading
    const reading = typeof heading === 'string' && heading.startsWith(`${text}（`)
      ? heading.slice(text.length + 1).split('）')[0]
      : ''
    return { text, lookup: { reading: /^[ぁ-ゖ]*$/.test(reading) ? reading : '', meaning: '' } }
  }
  return { text }
}

function readConnection(value: unknown, parts: Part[]): Connection {
  const fragments: Fragment[] = array(value).map((value) => {
    if (typeof value === 'string') return { text: value, parts: [] }
    const fragment = object(value)
    const text = localized(fragment.text)
    if (fragment.parts === undefined) return { text, parts: [] }
    const indices = array(fragment.parts).map((index) => {
      if (typeof index !== 'number' || !Number.isInteger(index) || !parts[index]) invalid()
      return index
    })
    const entry = fragment.entry ?? (indices.length === 1 ? indices[0] : undefined)
    if (typeof entry !== 'number' || !indices.includes(entry) || !parts[entry].lookup) invalid()
    return { text, parts: indices, entry }
  })
  const entries = [...new Set(fragments.flatMap(({ entry }) => entry === undefined ? [] : [entry]))]
  if (entries.length < 2) invalid()
  return { fragments, entries }
}

export function readEdition(value: unknown): Edition {
  const { date, revision = 1, kanji: rawKanji, sentences: rawSentences } = object(value)
  if (!isEditionDate(date)) invalid()
  const { study: rawStudy, character, examples } = object(rawKanji)
  const study = rawStudy ? object(rawStudy) : undefined
  const kanji: Kanji = {
    character: string(character),
    study: study && {
      meaning: localized(study.meaning),
      kun: array(study.kun).map(string),
      on: array(study.on).map(string),
      strokes: positiveInteger(study.strokes),
    },
    examples: array(examples).map((value) => {
      const { word, reading, meaning, type } = object(value)
      return {
        word: string(word), reading: string(reading), meaning: localized(meaning),
        type: type === 'kun' || type === 'on' ? type : undefined,
      }
    }),
  }
  const sentences = array(rawSentences).map((value) => {
    const sentence = object(value)
    const parts = array(sentence.parts).map(readPart)
    if (!parts.length) invalid()
    return {
      parts,
      connections: array(sentence.connections ?? []).map((value) => readConnection(value, parts)),
      translation: localized(sentence.translation),
    }
  })
  if (!kanji.character || !sentences.length) invalid()
  return { date, revision: positiveInteger(revision), kanji, sentences }
}

export function connectionLanguage(connection: Connection, language: Language): Language {
  return language === 'ru' && connection.fragments.every(({ text }) => (
    typeof text === 'string' ? !/\p{L}/u.test(text) : Boolean(text.ru)
  )) ? 'ru' : 'en'
}

const monthReadings = [
  'いちがつ', 'にがつ', 'さんがつ', 'しがつ', 'ごがつ', 'ろくがつ',
  'しちがつ', 'はちがつ', 'くがつ', 'じゅうがつ', 'じゅういちがつ', 'じゅうにがつ',
]
const dayReadings = [
  'ついたち', 'ふつか', 'みっか', 'よっか', 'いつか', 'むいか', 'なのか', 'ようか', 'ここのか', 'とおか',
  'じゅういちにち', 'じゅうににち', 'じゅうさんにち', 'じゅうよっか', 'じゅうごにち', 'じゅうろくにち',
  'じゅうしちにち', 'じゅうはちにち', 'じゅうくにち', 'はつか', 'にじゅういちにち', 'にじゅうににち',
  'にじゅうさんにち', 'にじゅうよっか', 'にじゅうごにち', 'にじゅうろくにち', 'にじゅうしちにち',
  'にじゅうはちにち', 'にじゅうくにち', 'さんじゅうにち', 'さんじゅういちにち',
]

export function readingHeading(date: string): Passage {
  const calendar = new Date(date)
  const month = calendar.getUTCMonth()
  const day = calendar.getUTCDate()
  const format = (language: Language, includeDay = false) => new Intl.DateTimeFormat(language, {
    month: 'long', day: includeDay ? 'numeric' : undefined, timeZone: 'UTC',
  }).format(calendar)
  const parts: Part[] = [
    { text: `${month + 1}${uiLabels.monthSuffix}`, lookup: { reading: monthReadings[month], meaning: { en: format('en'), ru: format('ru') } } },
    { text: `${day}${uiLabels.daySuffix}`, lookup: { reading: dayReadings[day - 1], meaning: { en: `Day ${day} of the month.`, ru: `${day}-е число месяца.` } } },
    { text: uiLabels.particle, lookup: { reading: '', meaning: { en: 'Links a noun or phrase to a noun.', ru: 'Связывает слово или оборот с существительным.' } } },
    { text: uiLabels.reading, lookup: { reading: 'よみもの', meaning: { en: 'Something to read.', ru: 'Текст для чтения.' } } },
  ]
  return {
    parts,
    connections: [{
      entries: [2, 1, 3],
      fragments: [
        { text: { en: 'This particle', ru: 'Эта частица' }, parts: [2], entry: 2 },
        { text: { en: ' links ', ru: ' связывает ' }, parts: [] },
        { text: { en: 'the date', ru: 'дату' }, parts: [0, 1], entry: 1 },
        { text: { en: ' to ', ru: ' с ' }, parts: [] },
        { text: { en: 'what belongs to that day', ru: 'тем, что относится к этому дню' }, parts: [3], entry: 3 },
        { text: '.', parts: [] },
      ],
    }],
    translation: { en: `Reading for ${format('en', true)}.`, ru: `Чтение на ${format('ru', true)}.` },
  }
}

export const congratulations: Passage = {
  parts: [
    { text: '読了', lookup: { reading: 'どくりょう', meaning: { en: 'Finishing a piece of reading.', ru: 'Завершение чтения.' } } },
    { text: 'おめでとう', lookup: { reading: '', meaning: { en: 'Congratulations!', ru: 'Поздравляю!' } } },
    { text: '！' },
  ],
  connections: [],
  translation: { en: 'Congratulations on finishing the reading!', ru: 'Поздравляю с завершением чтения!' },
}
