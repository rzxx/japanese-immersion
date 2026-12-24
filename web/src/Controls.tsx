import { useRef, useState, type FormEvent } from 'react'
import { Button } from '@ui-sdk/react/button'
import { Dialog, DialogBackdrop, DialogClose, DialogContent, DialogTitle, DialogTrigger } from '@ui-sdk/react/dialog'
import { Input } from '@ui-sdk/react/input'
import { Select, SelectContent, SelectItem, SelectItemIndicator, SelectTrigger } from '@ui-sdk/react/select'
import { ArrowLeft, Check, ChevronDown, Cloud, Copy, Lightbulb, Link2, RotateCcw, Settings, X } from 'lucide-react'
import type { Language } from './edition.ts'
import { messages, type HelpPreference } from './language.ts'
import { contentColumn, formField, headerLayout, headerTitle, iconButton, textButton } from './Layout.tsx'
import { newSyncKey, type Progress } from './progress.ts'
import { isSyncKey } from './progress-schema.ts'
import { uiEmphasis, uiLabels } from './uiText.ts'

const backdrop = 'fixed inset-0 bg-black/60'
const dialog = 'fixed inset-0 m-auto h-fit max-h-[calc(100dvh-2rem)] overflow-auto rounded-[28px] bg-surface p-6 text-ink sm:p-7'
const card = 'grid min-w-0 gap-3 rounded-2xl bg-surface p-4'
const cardTitle = 'flex items-center gap-3 font-semibold text-accent [&>svg]:size-5'
const languageNames = { en: 'English', ru: 'Русский' }

function ShareControl({ url, language }: { url: string; language: Language }) {
  const copy = messages[language]
  return <Dialog>
    <DialogTrigger className={`${textButton} justify-self-start`} aria-label={copy.share}>
      <Link2 /><span lang="ja" className="font-normal">{uiLabels.share}</span>
    </DialogTrigger>
    <DialogBackdrop className={backdrop} />
    <DialogContent className={`${dialog} w-[min(560px,calc(100%-2rem))]`} lang={language} initialFocus="content">
      <div className="mb-3 flex items-center justify-between gap-2">
        <DialogTitle className="text-xl">{copy.share}</DialogTitle>
        <DialogClose className={iconButton} aria-label={copy.close}><X /></DialogClose>
      </div>
      <CopyField value={url} label={copy.share} action={copy.copyLink} copied={copy.copied} />
    </DialogContent>
  </Dialog>
}

function CopyField({ value, label, action, copied, secret = false }: { value: string; label: string; action: string; copied: string; secret?: boolean }) {
  const field = useRef<HTMLInputElement>(null)
  const [didCopy, setDidCopy] = useState(false)
  const [manualCopy, setManualCopy] = useState(false)
  async function copy() {
    try {
      await navigator.clipboard.writeText(value)
      setDidCopy(true)
    } catch {
      setManualCopy(true)
      requestAnimationFrame(() => field.current?.focus())
    }
  }
  return <div className="flex w-full flex-wrap gap-2">
    <Input ref={field} className={formField} aria-label={label} value={value}
      type={secret && !manualCopy ? 'password' : 'text'} readOnly onFocus={(event) => event.target.select()} />
    <Button className={`${textButton} bg-selection`} onClick={copy}>
      <Copy /><span aria-live="polite">{didCopy ? copied : action}</span>
    </Button>
  </div>
}

type LanguageProps = {
  language: Language; systemLanguage: Language; preference: HelpPreference;
  setPreference: (preference: HelpPreference) => void;
}

type SettingsProps = LanguageProps & { progress: Progress; resetGuide: () => void; shareUrl?: string }

export function SettingsControl({ progress, resetGuide, shareUrl, ...languageProps }: SettingsProps) {
  const { language } = languageProps
  const copy = messages[language]
  return <Dialog>
    <DialogTrigger className={iconButton} aria-label={copy.settings} title={copy.settings}><Settings /></DialogTrigger>
    <DialogContent className="fixed inset-0 m-0 h-dvh max-h-none w-full max-w-none overflow-auto bg-paper font-ui text-ink"
      lang={language} initialFocus="content">
      <header className={headerLayout}>
        <DialogClose className={`${iconButton} -ms-3 text-ink`} aria-label={copy.close} title={copy.back}><ArrowLeft /></DialogClose>
        <DialogTitle className={headerTitle} lang="ja">{uiLabels.settings}</DialogTitle>
      </header>
      <div className={`${contentColumn} grid gap-4 py-3 pb-10`}>
        <section className={card}>
          <h3 className={cardTitle} lang="ja"><Lightbulb />{uiEmphasis.hints}</h3>
          <LanguageControl {...languageProps} />
          <DialogClose className={`${textButton} -ms-3 justify-self-start`} onClick={resetGuide}>
            <RotateCcw />{copy.showGuide}
          </DialogClose>
        </section>
        <SyncSettings language={language} progress={progress} />
        {shareUrl && <ShareControl url={shareUrl} language={language} />}
      </div>
    </DialogContent>
  </Dialog>
}

function LanguageControl({ language, systemLanguage, preference, setPreference }: LanguageProps) {
  const copy = messages[language]
  const options = ['system', 'en', 'ru'] as const
  const label = (value: HelpPreference) => value === 'system' ? `${uiLabels.systemLanguage} (${languageNames[systemLanguage]})` : languageNames[value]

  return <Select<HelpPreference> value={preference} presentation="auto" virtualFocus
    onValueChange={(value) => { if (value) setPreference(value) }}>
    <SelectTrigger aria-label={copy.language} className="-mx-2 flex min-h-14 items-center justify-between gap-3 rounded-lg px-2 py-2 text-start hover:bg-tonal/50 data-open:bg-tonal">
      <span className="grid gap-0.5">
        <span lang="ja">{uiLabels.language}</span>
        <span className="text-sm text-accent" lang={preference === 'system' ? 'ja' : preference}>{label(preference)}</span>
      </span>
      <ChevronDown className="size-4 shrink-0 text-muted" aria-hidden="true" />
    </SelectTrigger>
    <SelectContent aria-label={copy.language} align="end" sideOffset={4} className={[
      'group/languages overflow-auto border border-outline bg-surface font-ui text-ink',
      'data-[presentation=popover]:min-w-48 data-[presentation=popover]:max-w-[calc(100vw-2rem)] data-[presentation=popover]:rounded-xl data-[presentation=popover]:border-muted/50 data-[presentation=popover]:p-1',
      'data-[presentation=sheet]:mx-auto data-[presentation=sheet]:w-full data-[presentation=sheet]:max-w-[36rem] data-[presentation=sheet]:rounded-t-3xl data-[presentation=sheet]:border-b-0 data-[presentation=sheet]:px-4 data-[presentation=sheet]:pt-3 data-[presentation=sheet]:pb-[max(1.5rem,env(safe-area-inset-bottom))]',
    ].join(' ')}>
      <div className="hidden group-data-[presentation=sheet]/languages:block" aria-hidden="true">
        <div className="mx-auto mb-5 h-1 w-8 rounded-full bg-muted/70" />
        <p className="mb-2 px-3 text-lg font-medium" lang="ja">{uiLabels.language}</p>
      </div>
      {options.map((value) => <SelectItem key={value} value={value} label={label(value)} className={[
        'group/item flex min-h-9 cursor-pointer items-center justify-between gap-4 rounded-lg px-3 text-sm outline-none data-highlighted:bg-selection',
        'group-data-[presentation=sheet]/languages:min-h-13 group-data-[presentation=sheet]/languages:text-base',
      ].join(' ')}>
        <span lang={value === 'system' ? 'ja' : value}>{label(value)}</span>
        <SelectItemIndicator keepMounted className="grid size-5 shrink-0 place-items-center text-accent group-data-[presentation=sheet]/languages:rounded-full group-data-[presentation=sheet]/languages:border-2 group-data-[presentation=sheet]/languages:border-muted group-data-[presentation=sheet]/languages:data-selected:border-accent" aria-hidden="true">
          <Check className="invisible size-4 group-data-selected/item:visible group-data-[presentation=sheet]/languages:hidden" />
          <span className="invisible size-2.5 rounded-full bg-accent group-data-selected/item:visible group-data-[presentation=popover]/languages:hidden" />
        </SelectItemIndicator>
      </SelectItem>)}
    </SelectContent>
  </Select>
}

function SyncSettings({ language, progress }: { language: Language; progress: Progress }) {
  const copy = messages[language]
  const [invalid, setInvalid] = useState(false)
  const status = progress.status === 'syncing' ? copy.syncing : progress.status === 'synced' ? copy.synced : progress.status === 'error' ? copy.syncError : ''

  function connect(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const key = String(new FormData(event.currentTarget).get('key') ?? '').trim().toLowerCase()
    setInvalid(!isSyncKey(key))
    if (isSyncKey(key)) progress.connect(key)
  }

  return <section className={card} aria-labelledby="sync-heading">
    <h3 id="sync-heading" className={cardTitle} aria-label={copy.sync} lang="ja"><Cloud />{uiEmphasis.sync}</h3>
    <p className="text-sm text-muted">{copy.syncDescription}</p>
    {progress.key ? <>
      <CopyField key={progress.key} value={progress.key} secret label={copy.key} action={copy.copyKey} copied={copy.copied} />
      <p className="min-h-5 text-sm text-muted" role="status">{status}</p>
      <div className="-ms-3 flex flex-wrap">
        <Button className={textButton} disabled={progress.status === 'syncing'} onClick={() => void progress.sync(true)}>{copy.syncNow}</Button>
        <Button className={textButton} onClick={() => { setInvalid(false); progress.connect(null) }}>{copy.disconnect}</Button>
      </div>
    </> : <>
      <form method="post" className="flex w-full flex-wrap gap-2" onSubmit={connect}>
        <label className="sr-only" htmlFor="sync-key">{copy.key}</label>
        <Input className={formField} id="sync-key" name="key" placeholder={copy.key} type="password" autoComplete="off" required
          spellCheck={false} aria-invalid={invalid || undefined} aria-describedby={invalid ? 'sync-key-error' : undefined}
          onChange={() => setInvalid(false)} />
        <Button className={`${textButton} bg-selection`} type="submit">{copy.connect}</Button>
        {invalid && <p className="w-full text-sm text-muted" role="alert" id="sync-key-error">{copy.invalidKey}</p>}
      </form>
      <Button className={`${textButton} -ms-3 justify-self-start`} onClick={() => progress.connect(newSyncKey())}>{copy.createKey}</Button>
    </>}
  </section>
}
