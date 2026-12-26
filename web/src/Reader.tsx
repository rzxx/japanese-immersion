import { useEffect, useLayoutEffect, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode, type RefObject } from 'react'
import { Button } from '@ui-sdk/react/button'
import { Drawer, DrawerContent, DrawerTitle } from '@ui-sdk/react/drawer'
import { ArrowRightLeft, Check, ChevronUp, Languages, RotateCcw, Sparkles } from 'lucide-react'
import { congratulations, connectionLanguage, localize, readingHeading, type Connection, type Edition, type Language, type Passage } from './edition.ts'
import { messages } from './language.ts'
import { contentColumn, headerTitle, ScreenHeader, textButton, tonalIcon } from './Layout.tsx'
import { uiLabels } from './uiText.ts'
import { Link } from './navigation.tsx'
import { ReaderTutorial } from './ReaderTutorial.tsx'
import { readStored, writeStored } from './storage.ts'

type Scope = number | 'heading' | 'congratulations'
type WordHelp = { kind: 'word' | 'choose' | 'relationship'; scope: Scope; part: number; connections: Connection[] }
type Help = WordHelp | { kind: 'confirm'; scope: number | 'heading' } | { kind: 'restore'; scope: number } | { kind: 'headingTranslation'; scope: 'heading' }
type GuideMark = 'word' | 'connection' | 'explore' | 'touch' | 'desktop' | 'interface' | 'skipped'
type Guide = Partial<Record<GuideMark, boolean>>
type Lesson = 'word' | 'lookup' | 'findConnection' | 'connection' | 'partner' | 'colors' | 'explore' | 'confirm' | 'interface'
const guideKey = 'reader-tutorial'
const colors = ['gold', 'blue', 'purple', 'rose']
const highlightColors = 'data-[highlight=selected]:bg-selection data-[highlight=gold]:bg-gold data-[highlight=blue]:bg-blue data-[highlight=purple]:bg-purple data-[highlight=rose]:bg-rose'
const partBox = 'inline-block max-w-full align-top whitespace-pre-wrap wrap-anywhere [font:inherit]'
const closingPunctuation = /^[、。，．!?！？…）)」』】〕〉》％]/u
const clueTitle = 'min-w-0 text-[23px] leading-snug font-semibold wrap-anywhere'
const clueBody = 'text-[17px] leading-relaxed wrap-anywhere'
const tutorialAction = 'data-tutorial-action:bg-accent data-tutorial-action:text-paper data-tutorial-action:ring-2 data-tutorial-action:ring-accent data-tutorial-action:ring-offset-2 data-tutorial-action:ring-offset-paper data-tutorial-action:hover:bg-accent'
const sentenceAction = [
  'sentence-check pointer-events-none absolute end-0 top-0 grid size-9 place-items-center rounded-full text-accent opacity-0 transition-opacity [&>svg]:size-4.5',
  'focus-visible:pointer-events-auto focus-visible:bg-surface focus-visible:opacity-100',
  'data-tutorial-check:pointer-events-auto data-tutorial-check:opacity-100',
  'mouse:pointer-events-auto mouse:start-full mouse:end-auto mouse:ms-1 mouse:not-data-tutorial-action:bg-surface',
  'mouse:group-hover:opacity-100 mouse:group-focus-within:opacity-100',
  'mouse:group-data-active-passage:opacity-100 mouse:data-checked:opacity-100',
  tutorialAction,
].join(' ')

export function resetGuide() { writeStored(guideKey, null) }

function useMedia(query: string) {
  const [matches, setMatches] = useState(() => matchMedia(query).matches)
  useEffect(() => {
    const media = matchMedia(query)
    const update = () => setMatches(media.matches)
    media.addEventListener('change', update)
    return () => media.removeEventListener('change', update)
  }, [query])
  return matches
}

function relationshipColors(help: WordHelp) {
  const roles = new Map<number, string>([[help.part, 'selected']])
  const highlights = new Map(roles)
  if (help.kind === 'choose') {
    const partners = [...new Set(help.connections.flatMap(({ entries }) => entries))]
      .filter((index) => index !== help.part).sort((a, b) => a - b)
    partners.forEach((index, order) => highlights.set(index, colors[order % colors.length]))
  } else if (help.kind === 'relationship') {
    for (const { fragments } of help.connections) {
      for (const { entry, parts } of fragments) {
        if (entry === undefined) continue
        if (!roles.has(entry)) roles.set(entry, colors[(roles.size - 1) % colors.length])
        for (const index of parts) highlights.set(index, roles.get(entry)!)
      }
    }
    highlights.set(help.part, 'selected')
  }
  return { roles, highlights }
}

type PassageTextProps = {
  passage: Passage; language: Language; highlights?: Map<number, string>; whole?: boolean; selected?: number;
  entries?: Set<number>; fullLine?: boolean; onWord: (index: number) => void; onHold?: () => void;
}

function suppressHoldRelease(pointerId: number) {
  const controller = new AbortController()
  const options = { capture: true, signal: controller.signal }
  let timeout: number | undefined

  function stop() {
    window.clearTimeout(timeout)
    controller.abort()
  }

  // The translation prompt can move underneath the finger before the browser sends its click.
  window.addEventListener('click', (event) => {
    if (event.detail === 0 || ('pointerId' in event && event.pointerId !== pointerId)) return
    event.preventDefault()
    event.stopImmediatePropagation()
    stop()
  }, options)
  window.addEventListener('pointerdown', stop, options)
  window.addEventListener('pointercancel', stop, options)
  window.addEventListener('blur', stop, { signal: controller.signal })
  window.addEventListener('pointerup', () => {
    window.clearTimeout(timeout)
    timeout = window.setTimeout(stop, 350)
  }, { ...options, once: true })
  return stop
}

function PassageText({ passage, language, highlights, whole, selected, entries, fullLine, onWord, onHold }: PassageTextProps) {
  const text = useRef<HTMLSpanElement>(null)
  const press = useRef<{ id: number; x: number; y: number; cancel: () => void } | null>(null)
  const suppressRelease = useRef<(() => void) | null>(null)
  const [holding, setHolding] = useState(false)
  const groups = useMemo(() => {
    const result: number[][] = []
    passage.parts.forEach((part, index) => {
      const previous = result.at(-1)
      if (previous && !part.lookup && closingPunctuation.test(part.text)) previous.push(index)
      else result.push([index])
    })
    return result
  }, [passage])

  useEffect(() => () => {
    press.current?.cancel()
    suppressRelease.current?.()
  }, [])

  function stopHold() {
    press.current?.cancel()
    press.current = null
    setHolding(false)
  }

  function startHold(event: PointerEvent<HTMLSpanElement>) {
    if (!onHold || !event.isPrimary || event.button !== 0) return
    const controller = new AbortController()
    const options = { capture: true, signal: controller.signal }
    window.addEventListener('blur', stopHold, { signal: controller.signal })
    window.addEventListener('scroll', stopHold, options)
    window.addEventListener('pointerdown', stopHold, options)
    const timer = window.setTimeout(() => {
      stopHold()
      suppressRelease.current = suppressHoldRelease(event.pointerId)
      onHold()
    }, 500)
    press.current = {
      id: event.pointerId, x: event.clientX, y: event.clientY,
      cancel() {
        window.clearTimeout(timer)
        controller.abort()
      },
    }
    setHolding(true)
  }

  function moveHold(event: PointerEvent<HTMLSpanElement>) {
    const start = press.current
    if (start?.id === event.pointerId && Math.hypot(event.clientX - start.x, event.clientY - start.y) > 10) stopHold()
  }

  function moveWord(event: KeyboardEvent<HTMLSpanElement>) {
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
    const words = Array.from(text.current?.querySelectorAll<HTMLButtonElement>('button[data-part]') ?? [])
    const current = words.indexOf(event.target as HTMLButtonElement)
    if (current < 0) return
    const next = words[current + (event.key === 'ArrowRight' ? 1 : -1)]
    if (!next) return
    event.preventDefault()
    next.focus()
    next.click()
  }

  function renderPart(index: number) {
    const part = passage.parts[index]
    const highlight = whole ? 'selected' : entries?.has(index) ? 'gold' : highlights?.get(index)
    const className = `${partBox} ${highlightColors}`
    if (!part.lookup) return <span key={index} className={className} data-span-box="" data-highlight={highlight}>{part.text}</span>
    return <button key={index} data-reader-interactive="" data-span-box="" data-highlight={highlight}
      data-selected={selected === index || undefined} data-part={index}
      className={`${className} text-start [touch-action:inherit] focus-visible:outline-offset-0 mouse:hover:not-data-highlight:bg-selection data-selected:underline data-selected:underline-offset-[.12em]`}
      type="button" aria-label={messages[language].lookup(part.text)} onClick={() => onWord(index)}>{part.text}</button>
  }

  return (
    <span ref={text} className={`${fullLine ? 'block ' : ''}select-none [touch-action:pan-y_pinch-zoom] [-webkit-touch-callout:none]`}
      lang="ja" data-passage-text="" data-holding={holding || undefined} data-whole={whole || undefined}
      onPointerDown={startHold} onPointerMove={moveHold} onPointerUp={stopHold} onPointerLeave={stopHold}
      onPointerCancel={stopHold} onKeyDown={moveWord}
      onContextMenu={onHold ? (event) => event.preventDefault() : undefined}>
      {groups.map((indices) => indices.length === 1 ? renderPart(indices[0]) : (
        <span key={indices[0]} className="inline-block max-w-full align-top">{indices.map(renderPart)}</span>
      ))}
    </span>
  )
}

function ClueHeading({ drawer, children }: { drawer: boolean; children: ReactNode }) {
  return drawer ? <DrawerTitle className={clueTitle} lang="ja">{children}</DrawerTitle> : <h2 className={clueTitle} lang="ja">{children}</h2>
}

type ClueProps = {
  help: Help; passage: Passage; language: Language; drawer: boolean;
  action?: 'connection' | 'confirm';
  roles: Map<number, string>; partners: Map<number, string>; onConnection: () => void;
  onPartner: (part: number) => void; onConfirm: () => void;
  confirmButton: RefObject<HTMLButtonElement | null>;
}

function Clue({ help, passage, language, drawer, action, roles, partners, onConnection, onPartner, onConfirm, confirmButton }: ClueProps) {
  const copy = messages[language]
  if (help.kind === 'confirm' || help.kind === 'restore') {
    const restore = help.kind === 'restore'
    const prompt = restore ? '訳を隠しますか？' : help.scope === 'heading' ? '見出しを訳しますか？' : 'この文を訳しますか？'
    const label = restore ? copy.hideTranslation : copy.showTranslation
    return <div className="flex items-center justify-between gap-3">
      <ClueHeading drawer={drawer}>{prompt}</ClueHeading>
      <Button ref={confirmButton} className={`${tonalIcon} ${tutorialAction}`} data-tutorial-action={action === 'confirm' || undefined}
        onClick={onConfirm} aria-label={label} title={label}>
        {restore ? <RotateCcw /> : <Languages />}
      </Button>
    </div>
  }
  if (help.kind === 'headingTranslation') {
    return <>
      <ClueHeading drawer={drawer}>訳</ClueHeading>
      <p className={`${clueBody} mt-4`} lang={language}>{localize(passage.translation, language)}</p>
    </>
  }
  if (help.kind === 'word') {
    const word = passage.parts[help.part]
    const lookup = word.lookup!
    const hasConnections = help.connections.length > 0
    return <div className="grid gap-4">
      <div className="flex items-center justify-between gap-3">
        <div className="grid min-w-0 gap-1">
          {lookup.reading && lookup.reading !== word.text && <p className="text-sm font-medium text-muted" lang="ja">{lookup.reading}</p>}
          <ClueHeading drawer={drawer}>{word.text}</ClueHeading>
        </div>
        {hasConnections && <Button className={`${tonalIcon} ${tutorialAction}`} data-tutorial-action={action === 'connection' || undefined}
          onClick={onConnection} aria-label={copy.connection} title={copy.connection}>
          <ArrowRightLeft />
        </Button>}
      </div>
      {lookup.meaning && <p className={clueBody} lang={language}>{localize(lookup.meaning, language)}</p>}
    </div>
  }
  return <div className="grid gap-4">
    <ClueHeading drawer={drawer}>つながり</ClueHeading>
    {help.kind === 'choose' ? <>
      <p className="sr-only" lang={language}>{copy.partner}</p>
      <div className="flex flex-wrap gap-2">{[...partners].filter(([index]) => index !== help.part).map(([index, color]) => (
        <Button key={index} className={`${highlightColors} min-h-10 min-w-14 rounded-full px-3 text-sm font-medium`}
          data-highlight={color} lang="ja" onClick={() => onPartner(index)}>{passage.parts[index].text}</Button>
      ))}</div>
    </> : help.connections.map((connection, index) => {
      const locale = connectionLanguage(connection, language)
      return <p className={clueBody} lang={locale} key={index}>{connection.fragments.map(({ entry, text }, fragmentIndex) => (
        <span key={fragmentIndex} className={`${highlightColors} data-[highlight=selected]:underline`}
          data-highlight={entry === undefined ? undefined : roles.get(entry)}>{localize(text, locale)}</span>
      ))}</p>
    })}
  </div>
}

type ReaderProps = {
  edition: Edition; language: Language; guideVersion: number; onComplete: (date: string) => void; actions: ReactNode;
}

export function Reader({ edition, language, guideVersion, onComplete, actions }: ReaderProps) {
  const copy = messages[language]
  const heading = useMemo(() => readingHeading(edition.date), [edition.date])
  const sessionKey = `sentences:${edition.date}:${edition.revision}`
  const [checked, setChecked] = useState(() => {
    const saved: unknown = readStored(sessionKey, [], 'sessionStorage')
    return new Set<number>(Array.isArray(saved) ? saved.filter((index) => Number.isInteger(index) && index >= 0 && index < edition.sentences.length) : [])
  })
  const [help, setHelp] = useState<Help | null>(null)
  const [guide, setGuide] = useState<Guide>(() => readStored(guideKey, {}))
  const [lesson, setLesson] = useState<Lesson | null>(null)
  const drawer = useMedia('(max-width: 1099px), (hover: none), (pointer: coarse)')
  const pointer = useMedia('(hover: hover) and (pointer: fine)')
  const [touchUsed, setTouchUsed] = useState(false)
  const gesture = pointer && !touchUsed ? 'desktop' : 'touch'
  const mobileClue = useRef<HTMLDivElement>(null)
  const frame = useRef<HTMLDivElement>(null)
  const confirmButton = useRef<HTMLButtonElement>(null)
  const checkTrigger = useRef<HTMLElement | null>(null)
  const complete = checked.size === edition.sentences.length
  const scope = help?.scope
  const firstSentence = edition.sentences.findIndex(({ parts }) => parts.some(({ lookup }) => lookup))
  const connectionSentence = edition.sentences.findIndex(({ connections }) => connections.length > 0)
  const needsConnection = !guide.connection && connectionSentence !== -1
  const needsPractice = !guide.skipped && firstSentence !== -1 && (!guide.word || !guide[gesture])
  const resumeLesson = !guide.explore ? 'word' : needsConnection ? 'findConnection' : 'explore'
  const activeLesson: Lesson | null = guide.skipped ? null : lesson ?? (needsPractice ? resumeLesson : null)
  const exploring = activeLesson === 'explore'

  useLayoutEffect(() => {
    if (!needsPractice || !checked.has(firstSentence)) return
    const updated = new Set(checked)
    updated.delete(firstSentence)
    setChecked(updated)
    writeStored(sessionKey, [...updated], 'sessionStorage')
  }, [checked, firstSentence, needsPractice, sessionKey])

  useEffect(() => {
    setGuide(readStored<Guide>(guideKey, {}))
    setLesson(null)
    setHelp(null)
  }, [guideVersion])

  function mark(mark: GuideMark) {
    if (guide[mark]) return
    const updated = { ...guide, ...readStored<Guide>(guideKey, {}), [mark]: true }
    setGuide(updated)
    writeStored(guideKey, updated)
  }

  function passageFor(scope: Scope) {
    if (scope === 'heading') return heading
    if (scope === 'congratulations') return congratulations
    return edition.sentences[scope]
  }

  function openWord(scope: Scope, part: number) {
    if (help?.kind === 'choose' && help.scope === scope && help.part !== part &&
      help.connections.some(({ entries }) => entries.includes(part))) {
      choosePartner(part)
      return
    }
    if (activeLesson === 'partner') return
    const connections = passageFor(scope).connections.filter(({ entries }) => entries.includes(part))
    setHelp({ kind: 'word', scope, part, connections })
    if (scope === 'congratulations') {
      mark('interface')
      setLesson(null)
    } else if (activeLesson === 'word' && scope === firstSentence) {
      mark('word')
      setLesson(needsConnection && connections.length ? 'connection' : 'lookup')
    } else if (activeLesson === 'lookup' || activeLesson === 'findConnection' || activeLesson === 'connection') {
      if (needsConnection && connections.length) setLesson('connection')
      else if (activeLesson === 'connection') setLesson('findConnection')
    } else if (activeLesson === 'colors') {
      startExploring()
    } else if (activeLesson === 'confirm') {
      checkTrigger.current = null
      setLesson(null)
    }
  }

  function choosePartner(part: number) {
    if (help?.kind !== 'choose') return
    const connections = help.connections.filter(({ entries }) => entries.includes(part))
    setHelp({ ...help, kind: 'relationship', connections })
    if (activeLesson === 'partner') setLesson('colors')
  }

  function dismiss() {
    const trigger = checkTrigger.current
    if (trigger && document.activeElement === confirmButton.current) trigger.focus({ preventScroll: true })
    checkTrigger.current = null
    setHelp(null)
    if (activeLesson !== 'findConnection') setLesson(null)
  }

  function startExploring() {
    mark('explore')
    setLesson(null)
  }

  function beginCheck(scope: number | 'heading', trigger?: HTMLElement) {
    checkTrigger.current = trigger ?? null
    setHelp(typeof scope === 'number' && checked.has(scope) ? { kind: 'restore', scope } : { kind: 'confirm', scope })
    if (activeLesson === 'explore' && scope === firstSentence) {
      setLesson('confirm')
    }
  }

  function setSentence(index: number, reveal: boolean) {
    const updated = new Set(checked)
    if (reveal) updated.add(index)
    else updated.delete(index)
    setChecked(updated)
    writeStored(sessionKey, [...updated], 'sessionStorage')
    if (updated.size === edition.sentences.length) {
      onComplete(edition.date)
      if (!guide.skipped && !guide.interface) setLesson('interface')
      requestAnimationFrame(() => frame.current?.querySelector('.completion')?.scrollIntoView({ block: 'nearest' }))
    }
  }

  function confirm() {
    if (scope === 'heading') {
      setHelp({ kind: 'headingTranslation', scope })
    } else if (typeof scope === 'number') {
      const reveal = help?.kind === 'confirm'
      if (reveal) {
        if (!activeLesson || activeLesson === 'confirm') mark(gesture)
      } else if (checkTrigger.current?.matches('.sentence-translation')) {
        checkTrigger.current = checkTrigger.current.closest('.sentence')?.querySelector('.sentence-check') ?? null
      }
      dismiss()
      setSentence(scope, reveal)
    }
  }

  useEffect(() => {
    if (activeLesson !== 'confirm' && (help?.kind === 'confirm' || help?.kind === 'restore') && checkTrigger.current) {
      confirmButton.current?.focus({ preventScroll: true })
    }
  }, [help, activeLesson])

  useEffect(() => {
    if (!help) return
    const outside = (event: MouseEvent) => {
      if (!event.composedPath().some((target) => target instanceof Element && target.matches('[data-reader-interactive], [data-clue], [data-reader-tutorial]'))) dismiss()
    }
    const escape = (event: globalThis.KeyboardEvent) => {
      if (!drawer && event.key === 'Escape' && !event.defaultPrevented &&
        !document.querySelector('[data-slot="dialog-content"][data-open]:not([data-reader-tutorial])')) dismiss()
    }
    document.addEventListener('click', outside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('click', outside)
      document.removeEventListener('keydown', escape)
    }
  }, [help, drawer, activeLesson])

  useEffect(() => {
    const sheet = mobileClue.current
    const active = frame.current?.querySelector<HTMLElement>('[data-active-passage]')
    if (!drawer || !sheet || !active) return
    const keepVisible = () => {
      const bottom = active.getBoundingClientRect().bottom
      const limit = window.innerHeight - sheet.offsetHeight - 16
      if (bottom > limit) window.scrollBy(0, bottom - limit)
    }
    const observer = new ResizeObserver(keepVisible)
    observer.observe(sheet)
    return () => observer.disconnect()
  }, [drawer, help])

  const selected = help && 'part' in help ? relationshipColors(help) : null
  const entries = activeLesson === 'findConnection'
    ? new Set(edition.sentences[connectionSentence].connections.flatMap((connection) => connection.entries)) : undefined
  const passageText = (partScope: Scope, hold?: () => void) => (
    <PassageText passage={passageFor(partScope)} language={language} onWord={(part) => openWord(partScope, part)} onHold={hold}
      fullLine={exploring && gesture === 'touch' && partScope === firstSentence}
      entries={partScope === connectionSentence ? entries : undefined}
      highlights={scope === partScope ? selected?.highlights : undefined}
      selected={scope === partScope && help && 'part' in help ? help.part : undefined}
      whole={scope === partScope && (help?.kind === 'confirm' || help?.kind === 'headingTranslation')} />
  )

  const clue = help && <Clue help={help} passage={passageFor(help.scope)} language={language} drawer={drawer}
    action={activeLesson === 'connection' || activeLesson === 'confirm' ? activeLesson : undefined}
    roles={selected?.roles ?? new Map()} partners={selected?.highlights ?? new Map()}
    confirmButton={confirmButton} onConfirm={confirm} onPartner={choosePartner}
    onConnection={() => {
      if (!('part' in help)) return
      mark('connection')
      const single = help.connections.length === 1
      setHelp({ ...help, kind: single ? 'relationship' : 'choose' })
      if (activeLesson === 'connection') setLesson(single ? 'colors' : 'partner')
    }} />

  let tutorial
  if (activeLesson) {
    const practice = `[data-sentence-index="${firstSentence}"] [data-passage-text]`
    const desktopCheck = gesture === 'desktop'
    const practiceTarget = desktopCheck ? practice : '[data-tutorial-row]'
    const checkTarget = desktopCheck ? ['[data-tutorial-check]'] : []
    const connection = `[data-sentence-index="${connectionSentence}"] [data-passage-text]`
    const clueSelector = '[data-tutorial-clue]'
    const selector = exploring ? practiceTarget : activeLesson === 'word' ? practice : activeLesson === 'findConnection' ? connection
      : activeLesson === 'interface' ? '[data-tutorial-completion]' : clueSelector
    const related = activeLesson === 'word' || activeLesson === 'interface' ? []
      : exploring ? [...checkTarget, ...(help ? [drawer ? '[data-slot="drawer-content"][data-clue]' : clueSelector] : [])]
      : activeLesson === 'confirm' ? [practiceTarget]
      : activeLesson === 'findConnection' ? [practice, ...(help ? [clueSelector] : [])]
      : [practice, ...(typeof scope === 'number' && scope !== firstSentence ? [`[data-sentence-index="${scope}"] [data-passage-text]`] : [])]
    const [title, description] = copy.tutorial[exploring && gesture === 'touch' ? 'exploreTouch' : activeLesson]
    let advance
    if (activeLesson === 'lookup' || activeLesson === 'colors') {
      const run = activeLesson === 'lookup' && needsConnection ? () => setLesson('findConnection') : startExploring
      advance = { label: copy.continueTutorial, run }
    } else if (activeLesson === 'interface') {
      advance = {
        label: copy.keepReading,
        run: () => { mark('interface'); setLesson(null) },
      }
    }
    tutorial = <ReaderTutorial stage={activeLesson} selector={selector} related={related.join(',')} exploring={exploring} clueOpen={!!help}
      language={language} title={title} description={description} advance={advance}
      onEscape={exploring || activeLesson === 'confirm' ? dismiss : undefined}
      onSkip={() => { mark('skipped'); setLesson(null) }} />
  }

  return <div ref={frame} className="min-h-dvh pb-16 data-sheet-open:pb-[58dvh]" data-sheet-open={drawer && !!help || undefined}
    onPointerDownCapture={(event) => setTouchUsed(event.pointerType === 'touch')}>
    <ScreenHeader actions={actions}>
      <h1 className={headerTitle} id="reading-heading" aria-label={heading.parts.map(({ text }) => text).join('')}
        data-active-passage={scope === 'heading' || undefined} lang="ja">
        {passageText('heading', () => beginCheck('heading'))}
      </h1>
    </ScreenHeader>
    <div className="relative mx-auto max-w-[620px]">
      <article className={`${contentColumn} pt-[46px] md:pt-16 mouse:max-md:pe-12`} aria-labelledby="reading-heading">
        <div className="grid gap-3">
          {edition.sentences.map((sentence, index) => {
            const revealed = checked.has(index)
            const tutorialCheck = exploring && firstSentence === index && gesture === 'desktop'
            return <div className="sentence group relative scroll-my-4 mouse:after:absolute mouse:after:inset-y-0 mouse:after:start-full mouse:after:w-1"
              key={index} data-sentence-index={index} data-active-passage={scope === index || undefined} data-tutorial-row={firstSentence === index || undefined}>
              <p className="japanese text-[22px] leading-[1.55] wrap-anywhere [line-break:strict]" lang="ja">
                {passageText(index, () => beginCheck(index))}
              </p>
              <Button className={sentenceAction} data-reader-interactive="" data-checked={revealed || undefined}
                data-tutorial-check={tutorialCheck || undefined} data-tutorial-action={tutorialCheck || undefined}
                aria-label={revealed ? copy.hideTranslation : copy.check} title={revealed ? copy.hideTranslation : copy.check}
                onClick={(event) => beginCheck(index, event.detail === 0 ? event.currentTarget : undefined)}>
                {revealed ? <ChevronUp /> : <Check />}
              </Button>
              {revealed && <button className="sentence-translation mt-1 block text-start text-base leading-relaxed text-accent" lang={language}
                data-reader-interactive="" type="button"
                onClick={(event) => beginCheck(index, event.detail === 0 ? event.currentTarget : undefined)}>
                {localize(sentence.translation, language)}
              </button>}
            </div>
          })}
        </div>
        {complete && <section className="completion mt-8 flex gap-3 rounded-2xl bg-surface p-4" aria-labelledby="completion-heading"
          data-active-passage={scope === 'congratulations' || undefined}>
          <Sparkles className="mt-0.5 size-5 shrink-0 text-accent motion-safe:animate-[pulse_600ms_ease-out_1]" aria-hidden="true" />
          <div className="grid gap-1">
            <h2 className="w-fit text-lg font-semibold" id="completion-heading" lang="ja" aria-label="読了おめでとう！" data-tutorial-completion="">
              {passageText('congratulations')}
            </h2>
            <div className="-ms-3 mt-1 flex flex-wrap">
              <Button className={textButton} onClick={() => {
                setChecked(new Set())
                writeStored(sessionKey, [], 'sessionStorage')
                dismiss()
                window.scrollTo(0, 0)
              }} aria-label={copy.restore}><RotateCcw /><span lang="ja">もう一度読む</span></Button>
              <Link href="/archive" className={textButton} aria-label={copy.archive}><span lang="ja">{uiLabels.archive}</span></Link>
            </div>
          </div>
        </section>}
      </article>
      {drawer ? <Drawer open={!!help} onOpenChange={(open) => { if (!open) dismiss() }} modal={false}
        closeOnOutsidePress={false} snapPoints={['content']} driver="pointer">
        <DrawerContent className="mx-auto flex max-h-[60dvh] min-h-[36dvh] w-full max-w-[620px] flex-col rounded-t-[28px] bg-surface text-ink"
          data-clue="" ref={mobileClue} lang={language} initialFocus="none">
          <div className="drawer-grip mx-auto mt-5 mb-6 h-1 w-8 shrink-0 touch-none rounded-full bg-muted" aria-hidden="true" />
          <div className="min-h-0 overflow-auto px-6 pb-[max(24px,env(safe-area-inset-bottom))] md:px-12" aria-live="polite">
            {help && <div data-tutorial-clue="">{clue}</div>}
          </div>
        </DrawerContent>
      </Drawer> : <aside className="absolute inset-y-0 left-full ms-4 w-[min(320px,calc((100vw-620px)/2-32px))]" data-reader-rail=""
        aria-label={copy.clue} data-clue={help ? '' : undefined} lang={language}>
        <div className="sticky top-6 mt-16 max-h-[calc(100dvh-3rem)] min-w-0 overflow-auto" aria-live="polite">
          {help && <div className="rounded-2xl bg-surface p-4" data-tutorial-clue="">{clue}</div>}
        </div>
      </aside>}
    </div>
    {tutorial}
  </div>
}
