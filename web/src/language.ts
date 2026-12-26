import type { Language } from './edition.ts'
import { readStored } from './storage.ts'

export type HelpPreference = Language | 'system'

export function preferredLanguage(): HelpPreference {
  const saved = readStored<unknown>('language', null)
  if (saved === 'en' || saved === 'ru') return saved
  return 'system'
}

export function deviceLanguage({ languages, language }: Pick<Navigator, 'languages' | 'language'> = navigator): Language {
  for (const tag of [...(languages ?? []), language]) {
    const base = tag?.split('-', 1)[0].toLowerCase()
    if (base === 'ru' || base === 'en') return base
  }
  return 'en'
}

export const messages = {
  en: {
    archive: 'Reading archive', kanji: 'Kanji of the day', reading: 'Reading',
    settings: 'Settings', share: 'Share this reading', copyLink: 'Copy link', copied: 'Copied',
    close: 'Close', back: 'Back', language: 'Help language', showGuide: 'Replay the reading tutorial',
    skipTutorial: 'Skip tutorial', continueTutorial: 'Continue', keepReading: 'Keep reading',
    tutorial: {
      word: ['Start with a word', 'Tap a highlighted word you’re curious about to see its reading and meaning.'],
      lookup: ['Read the clue', 'Use what you learn here to piece together the Japanese. You can look up as many words as you like.'],
      findConnection: ['Try a connected word', 'Open one of the words highlighted in gold to see how it connects to the other words.'],
      connection: ['See how the words connect', 'The arrows open a grammar clue for this word. Try tapping them.'],
      partner: ['Pick a related word', 'Choose one of the colored words to see how it connects to the word you looked up.'],
      colors: ['Match the colors', 'Each color links a part of the explanation to the Japanese it describes.'],
      explore: ['Explore at your own pace', 'Open more clues in the highlighted sentence. When you’re ready, click its checkmark.'],
      exploreTouch: ['Explore at your own pace', 'Open more clues in the highlighted sentence. When you’re ready, press and hold it.'],
      confirm: ['Reveal the translation', 'Tap the translation icon to compare it with your reading. You can still tap the Japanese afterward.'],
      interface: ['Read beyond the passage', 'The congratulations are Japanese too. Try tapping one of the highlighted words.'],
    },
    lookup: (word: string) => `Look up ${word}`, clue: 'Clue', connection: 'Connection', partner: 'Choose a word',
    check: 'Check sentence', showTranslation: 'Show translation', hideTranslation: 'Hide translation', restore: 'Read again',
    complete: 'Read', recent: 'Latest', examples: 'Examples', strokes: (count: number) => `${count} strokes`,
    loading: 'Loading…', unavailable: 'Couldn’t open the reading.', missing: 'This reading is unavailable.',
    archiveUnavailable: 'Couldn’t open the archive.', empty: 'No readings have been published yet.', retry: 'Try again',
    sync: 'Sync reading history', syncDescription: 'Sync saves completed dates online. Anyone with your key can see and add dates. Disconnecting keeps the saved history.',
    createKey: 'Create a recovery key', key: 'Recovery key', copyKey: 'Copy key', connect: 'Connect',
    syncNow: 'Sync now', disconnect: 'Disconnect this device', syncing: 'Syncing…', synced: 'History synced',
    syncError: 'Sync failed. Your history is saved on this device.', invalidKey: 'Enter the full recovery key.',
  },
  ru: {
    archive: 'Архив текстов', kanji: 'Кандзи дня', reading: 'Чтение',
    settings: 'Настройки', share: 'Поделиться текстом', copyLink: 'Копировать ссылку', copied: 'Скопировано',
    close: 'Закрыть', back: 'Назад', language: 'Язык подсказок', showGuide: 'Пройти обучение снова',
    skipTutorial: 'Пропустить обучение', continueTutorial: 'Продолжить', keepReading: 'Читать дальше',
    tutorial: {
      word: ['Начните со слова', 'Нажмите на любое выделенное слово. Подсказка покажет его чтение и значение.'],
      lookup: ['Прочитайте подсказку', 'Собирайте смысл японского текста по частям. Можно открывать подсказки к любым словам.'],
      findConnection: ['Попробуйте слово со связью', 'Нажмите на слово с жёлтой подсветкой, чтобы увидеть, как оно связано с другими словами.'],
      connection: ['Как связаны слова', 'Нажмите на стрелки, чтобы открыть грамматическую подсказку к этому слову.'],
      partner: ['Выберите связанное слово', 'Нажмите на одно из цветных слов, чтобы узнать, как оно связано с исходным словом.'],
      colors: ['Сопоставьте цвета', 'Каждый цвет связывает часть объяснения с соответствующим фрагментом японского текста.'],
      explore: ['Читайте в своём темпе', 'Откройте другие подсказки в выделенном предложении. Когда будете готовы, нажмите галочку рядом с ним.'],
      exploreTouch: ['Читайте в своём темпе', 'Откройте другие подсказки в выделенном предложении. Когда будете готовы, нажмите и удерживайте его.'],
      confirm: ['Откройте перевод', 'Нажмите на значок перевода, чтобы сравнить его со своим пониманием. Японские слова останутся доступны.'],
      interface: ['Читайте и за пределами текста', 'Поздравление тоже на японском. Попробуйте нажать на одно из выделенных слов.'],
    },
    lookup: (word: string) => `Подсказка к слову ${word}`, clue: 'Подсказка', connection: 'Связь', partner: 'Выберите слово',
    check: 'Проверить предложение', showTranslation: 'Показать перевод', hideTranslation: 'Скрыть перевод', restore: 'Прочитать снова',
    complete: 'Прочитано', recent: 'Последний', examples: 'Примеры', strokes: (count: number) => `Черт: ${count}`,
    loading: 'Загрузка…', unavailable: 'Не удалось открыть текст.', missing: 'Этот текст недоступен.',
    archiveUnavailable: 'Не удалось открыть архив.', empty: 'Текстов пока нет.', retry: 'Попробовать снова',
    sync: 'Синхронизация чтения', syncDescription: 'Даты прочитанных выпусков сохраняются на сервере. Любой, у кого есть ключ, может видеть и добавлять даты. При отключении история сохраняется.',
    createKey: 'Создать ключ восстановления', key: 'Ключ восстановления', copyKey: 'Копировать ключ', connect: 'Подключить',
    syncNow: 'Синхронизировать', disconnect: 'Отключить это устройство', syncing: 'Синхронизация…', synced: 'История синхронизирована',
    syncError: 'Ошибка синхронизации. История сохранена на этом устройстве.', invalidKey: 'Введите ключ восстановления целиком.',
  },
} as const
