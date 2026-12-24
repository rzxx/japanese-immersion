import { Fragment, useEffect, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/noto-sans-jp'
import 'virtual:noto-ui.css'
import { Button } from '@ui-sdk/react/button'
import { Check, List, RotateCcw } from 'lucide-react'
import { SettingsControl } from './Controls.tsx'
import { contentColumn, headerTitle, iconButton, ScreenHeader, textButton } from './Layout.tsx'
import { Reader, resetGuide } from './Reader.tsx'
import { localize, type Edition, type Kanji, type Language } from './edition.ts'
import { fetchArchive, fetchEdition, storedArchive, type Archive } from './feed.ts'
import { deviceLanguage, messages, preferredLanguage } from './language.ts'
import { kanjiUrl, Link, readingUrl, useRoute } from './navigation.tsx'
import { useProgress } from './progress.ts'
import { writeStored } from './storage.ts'
import { uiEmphasis, uiLabels } from './uiText.ts'
import './styles.css'

function useFeed(date: string | null, archive: Archive | null, attempt: number) {
  const editionPath = date ? archive?.editions[date] : undefined
  const [state, setState] = useState<{ path: string; attempt: number; edition: Edition | null }>()
  useEffect(() => {
    if (!editionPath) return
    const abort = new AbortController()
    fetchEdition(editionPath, abort.signal).then(
      (edition) => { if (!abort.signal.aborted) setState({ path: editionPath, attempt, edition }) },
      () => { if (!abort.signal.aborted) setState({ path: editionPath, attempt, edition: null }) },
    )
    return () => abort.abort()
  }, [editionPath, attempt])
  return state && state.path === editionPath && state.attempt === attempt ? state.edition : undefined
}

function App() {
  const { route, path } = useRoute()
  const [preference, setPreference] = useState(preferredLanguage)
  const [systemLanguage, setSystemLanguage] = useState(deviceLanguage)
  const language = preference === 'system' ? systemLanguage : preference
  const copy = messages[language]
  const progress = useProgress()
  const [guideVersion, setGuideVersion] = useState(0)
  const [archive, setArchive] = useState(storedArchive)
  const [attempt, setAttempt] = useState(0)
  const [finishedAttempt, setFinishedAttempt] = useState(-1)
  const navigationFocus = useRef<HTMLElement>(null)
  const previousPath = useRef(path)
  const lastReader = useRef<{ path: string; date: string }>(null)

  useEffect(() => {
    const update = () => setSystemLanguage(deviceLanguage())
    window.addEventListener('languagechange', update)
    return () => window.removeEventListener('languagechange', update)
  }, [])

  useEffect(() => {
    const abort = new AbortController()
    fetchArchive(abort.signal).then(
      (archive) => {
        if (abort.signal.aborted) return
        setArchive(archive)
        setFinishedAttempt(attempt)
      },
      () => { if (!abort.signal.aborted) setFinishedAttempt(attempt) },
    )
    return () => abort.abort()
  }, [attempt])

  useEffect(() => {
    if (path === previousPath.current) return
    previousPath.current = path
    navigationFocus.current?.focus({ preventScroll: true })
  }, [path])

  const reading = route.page === 'reader'
  const date = 'date' in route ? route.date ?? archive?.latest ?? null : archive?.latest ?? null
  const edition = useFeed(reading || route.page === 'kanji' ? date : null, archive, attempt)
  const retry = () => setAttempt((previous) => previous + 1)
  const pendingArchive = finishedAttempt !== attempt
  const back = route.page === 'archive' ? lastReader.current?.path ?? '/' : date ? readingUrl(date) : '/'
  const title = route.page === 'archive' ? uiLabels.archive : route.page === 'kanji'
    ? date === archive?.latest ? uiLabels.todayKanji : uiLabels.kanji
    : uiLabels.today

  useEffect(() => {
    if (reading && edition) lastReader.current = { path, date: edition.date }
  }, [edition, path, reading])

  useEffect(() => {
    document.title = route.page === 'archive' || route.page === 'kanji' ? `${title} · 日本語にひたる` : '日本語にひたる'
  }, [route.page, title])

  const actions = reading && <nav className="ms-auto flex shrink-0 items-center" aria-label={copy.reading}>
    <Link href="/archive" className={iconButton} aria-label={copy.archive} title={copy.archive}><List /></Link>
    <Link href={kanjiUrl(date)} className={iconButton} aria-label={copy.kanji} title={copy.kanji}>
      <span className="grid size-5 place-items-center rounded-[4px] border-2 text-sm leading-none font-semibold" aria-hidden="true">{uiEmphasis.kanjiIcon}</span>
    </Link>
    <SettingsControl language={language} systemLanguage={systemLanguage} preference={preference}
      setPreference={(next) => { setPreference(next); writeStored('language', next) }} progress={progress}
      shareUrl={edition ? new URL(readingUrl(edition.date), window.location.origin).href : undefined}
      resetGuide={() => { resetGuide(); setGuideVersion((version) => version + 1) }} />
  </nav>

  let page
  if (route.page === 'missing') page = <Status text={copy.missing} language={language} />
  else if (!archive && pendingArchive) page = <Status text={copy.loading} language={language} pending />
  else if (!archive) page = <Status text={route.page === 'archive' ? copy.archiveUnavailable : copy.unavailable} language={language} retry={retry} />
  else if (route.page === 'archive') page = <ArchivePage archive={archive} dates={progress.dates} language={language}
    selected={lastReader.current?.date ?? archive.latest} />
  else if (!date) page = <Status text={copy.empty} language={language} />
  else if (!archive.editions[date]) page = <Status text={pendingArchive ? copy.loading : copy.missing} language={language} pending={pendingArchive} />
  else if (edition === undefined) page = <Status text={copy.loading} language={language} pending />
  else if (!edition) page = <Status text={copy.unavailable} language={language} retry={retry} />
  else if (route.page === 'kanji') page = <KanjiPage kanji={edition.kanji} language={language} />
  else page = <Reader key={`${edition.date}:${edition.revision}`} edition={edition} language={language}
    guideVersion={guideVersion} onComplete={progress.record} actions={actions} />

  return <main ref={navigationFocus} tabIndex={-1} className="min-h-dvh outline-none">
    {(!reading || !edition) && <ScreenHeader actions={actions} back={!reading ? { href: back, label: copy.back } : undefined}>
      <h1 className={headerTitle} lang="ja">{title}</h1>
    </ScreenHeader>}
    {page}
  </main>
}

function Status({ text, language, retry, pending }: { text: string; language: Language; retry?: () => void; pending?: boolean }) {
  return <div className={`${contentColumn} pt-12 text-muted`} lang={language}>
    <p className="mb-3 flex items-center gap-2" role="status">
      {pending && <span className="size-2 rounded-full bg-accent motion-safe:animate-pulse" aria-hidden="true" />}
      {text}
    </p>
    {retry && <Button className={textButton} onClick={retry}><RotateCcw />{messages[language].retry}</Button>}
  </div>
}

function ArchivePage({ archive, dates, language, selected }: { archive: Archive; dates: Set<string>; language: Language; selected: string | null }) {
  const copy = messages[language]
  const days = Object.keys(archive.editions).sort().reverse()
  const dateLabel = new Intl.DateTimeFormat('ja', { dateStyle: 'long', timeZone: 'UTC' })
  return <section className="mx-auto w-full max-w-[620px] px-2 pb-10">
    {days.length === 0 && <p className="px-4 pt-4" lang={language}>{copy.empty}</p>}
    <ul className="grid gap-0.5">
      {days.map((date) => <li key={date}>
        <Link href={readingUrl(date)} data-selected={date === selected || undefined}
          className="archive-row flex min-h-14 items-center gap-3 rounded-xl px-4 font-normal hover:bg-surface data-selected:bg-selection data-selected:text-accent">
          <time dateTime={date} lang="ja">{dateLabel.format(new Date(date))}</time>
          <span className="ms-auto flex items-center gap-3 text-accent">
            {dates.has(date) && <span className="done" title={copy.complete}>
              <Check className="size-4.5" aria-hidden="true" /><span className="sr-only">{copy.complete}</span>
            </span>}
            {archive.latest === date && <span className="text-xs font-medium" lang="ja" aria-label={copy.recent}>最新号</span>}
          </span>
        </Link>
      </li>)}
    </ul>
  </section>
}

const readingTypes = [{ key: 'kun', jp: '訓読み', en: 'Kun’yomi' }, { key: 'on', jp: '音読み', en: 'On’yomi' }] as const

function KanjiPage({ kanji, language }: { kanji: Kanji; language: Language }) {
  const { character, study, examples } = kanji
  const copy = messages[language]
  const readings = readingTypes.map((type) => ({
    ...type, kana: study?.[type.key] ?? [], words: study ? examples.filter(({ type: key }) => key === type.key) : [],
  }))
  const otherExamples = readings.reduce(
    (remaining, group) => remaining.filter((example) => !group.words.includes(example)), examples,
  )
  return <section className={`${contentColumn} grid gap-6 py-5`}>
    <div className="grid justify-items-center gap-1 rounded-2xl bg-surface px-5 py-5 text-center">
      <p className="text-[86px] leading-[1.14]" lang="ja">{character}</p>
      {study && <>
        <p className="text-[22px] leading-8" lang={language}>{localize(study.meaning, language)}</p>
        <p className="text-xs font-medium text-muted" aria-label={copy.strokes(study.strokes)} lang="ja">{study.strokes}画</p>
      </>}
    </div>
    {readings.filter(({ kana, words }) => kana.length || words.length).map(({ key, jp, en, kana, words }) => (
      <section key={key} className="grid gap-3 border-t border-outline pt-4">
        <div className="grid gap-1 font-medium">
          <h2><span lang="ja">{jp}</span> · <span lang="en">{en}</span></h2>
          {kana.length > 0 && <p className="text-accent" lang="ja">{kana.join('・')}</p>}
        </div>
        <KanjiExamples examples={words} character={character} language={language} />
      </section>
    ))}
    {otherExamples.length > 0 && <section className="grid gap-3">
      <h2 className="font-medium" lang="ja" aria-label={copy.examples}>例</h2>
      <KanjiExamples examples={otherExamples} character={character} language={language} />
    </section>}
  </section>
}

function KanjiExamples({ examples, character, language }: { examples: Kanji['examples']; character: string; language: Language }) {
  if (!examples.length) return null
  return <ul className="grid gap-3">
    {examples.map((example, index) => <li key={index} className="grid gap-0.5">
      <p className="flex flex-wrap items-baseline gap-x-2.5" lang="ja">
        <span className="font-medium">{example.word.split(character).map((text, index) => (
          <Fragment key={index}>{index > 0 && <strong className="font-semibold text-accent">{character}</strong>}{text}</Fragment>
        ))}</span>
        <span className="text-sm text-muted">{example.reading}</span>
      </p>
      <p className="text-sm" lang={language}>{localize(example.meaning, language)}</p>
    </li>)}
  </ul>
}

createRoot(document.getElementById('root')!).render(<App />)
