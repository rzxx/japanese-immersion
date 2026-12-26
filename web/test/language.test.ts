import assert from 'node:assert/strict'
import { test } from 'node:test'
import { deviceLanguage } from '../src/language.ts'

test('selects the first supported language in browser preference order', () => {
  assert.equal(deviceLanguage({ languages: ['ja-JP', 'RU-kz', 'en'], language: 'ja-JP' }), 'ru')
  assert.equal(deviceLanguage({ languages: ['de', 'en-GB', 'ru-RU'], language: 'de' }), 'en')
  assert.equal(deviceLanguage({ languages: ['ruq', 'en'], language: 'ruq' }), 'en')
})

test('falls back to the browser language and then English', () => {
  assert.equal(deviceLanguage({ languages: [], language: 'ru-RU' }), 'ru')
  assert.equal(deviceLanguage({ languages: ['ja'], language: 'ru' }), 'ru')
  assert.equal(deviceLanguage({ languages: ['ja', 'de'], language: 'ja' }), 'en')
})
