import { useLayoutEffect, useRef, useState } from 'react'
import { bindPersistentLayer } from '@ui-sdk/core'
import { Button } from '@ui-sdk/react/button'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '@ui-sdk/react/dialog'
import type { Language } from './edition.ts'
import { textButton } from './Layout.tsx'
import { messages } from './language.ts'

type Box = { left: number; top: number; right: number; bottom: number; round?: boolean }
type Target = { stage: string; elements: HTMLElement[]; boxes: Box[]; dock: Box | null; width: number; height: number }
const focusable = 'button:not(:disabled):not([tabindex="-1"]), a[href]:not([tabindex="-1"])'
const travelMs = 500

function viewportBox(element: HTMLElement, width: number, height: number): Box | null {
  const rect = element.getBoundingClientRect()
  if (!rect.width || !rect.height) return null
  if (element.hasAttribute('data-tutorial-check')) {
    // The ring extends 4px beyond the button, leaving 8px before the dimming starts.
    const radius = Math.max(rect.width, rect.height) / 2 + 12
    const x = rect.left + rect.width / 2
    const y = rect.top + rect.height / 2
    return { left: x - radius, top: y - radius, right: x + radius, bottom: y + radius, round: true }
  }
  const gap = element.hasAttribute('data-tutorial-row') ? 4 : element.hasAttribute('data-tutorial-clue') ? 2 : 6
  const left = Math.max(0, rect.left - gap)
  const top = Math.max(0, rect.top - gap)
  const right = Math.min(width, rect.right + gap)
  const bottom = Math.min(height, rect.bottom + gap)
  if (left >= right || top >= bottom) return null
  return { left, top, right, bottom }
}

function sameBox(a: Box | null, b: Box | null) {
  return a === b || !!a && !!b && a.left === b.left && a.right === b.right && a.top === b.top && a.bottom === b.bottom && a.round === b.round
}

function explorationDock(width: number, height: number, row: Box, passageBottom: number, rail: DOMRect | undefined,
  clue: HTMLElement | null, sheet: HTMLElement | null): Box | null {
  const margin = 12
  const clueBottom = clue && rail ? clue.getBoundingClientRect().bottom + margin : 0
  const railTop = Math.round(Math.max(margin, row.top, clueBottom))
  if (rail && rail.width >= 220 && height - railTop >= 150) {
    return { left: rail.left, right: rail.right, top: railTop, bottom: height - margin }
  }
  // Leave the first row and the open clue sheet clear, including during the sheet's entrance.
  const limit = sheet ? height - sheet.offsetHeight - margin : height - margin
  const above = Math.floor(Math.min(row.top - margin, limit))
  const belowPassage = Math.ceil(Math.max(passageBottom, row.bottom) + margin)
  const below = limit - belowPassage >= 150 ? belowPassage : Math.ceil(Math.max(row.bottom + margin, margin))
  const left = Math.max(margin, row.left)
  const right = Math.min(width - margin, left + 380)
  if (limit - below >= 150 || limit - below >= above - margin && limit - below >= 48) {
    return { left, right, top: below, bottom: limit }
  }
  return above - margin >= 48 ? { left, right, top: margin, bottom: above } : null
}

function roundedRect({ left, top, right, bottom }: Box) {
  const radius = Math.min(8, (right - left) / 2, (bottom - top) / 2)
  return `M${left + radius} ${top} H${right - radius} Q${right} ${top} ${right} ${top + radius} ` +
    `V${bottom - radius} Q${right} ${bottom} ${right - radius} ${bottom} H${left + radius} ` +
    `Q${left} ${bottom} ${left} ${bottom - radius} V${top + radius} Q${left} ${top} ${left + radius} ${top} Z`
}

function circle({ left, top, right, bottom }: Box) {
  const radius = (right - left) / 2
  const y = (top + bottom) / 2
  return `M${left} ${y} A${radius} ${radius} 0 1 0 ${right} ${y} A${radius} ${radius} 0 1 0 ${left} ${y} Z`
}

function useSpotlight(stage: string, selector: string, related: string, exploring: boolean, clueOpen: boolean) {
  const [target, setTarget] = useState<Target | null>(null)
  useLayoutEffect(() => {
    let positioned = false
    let frame = 0
    const started = performance.now()
    const resize = new ResizeObserver(() => read())
    const observed = new WeakSet<HTMLElement>()
    function observe(element: HTMLElement | null) {
      if (!element || observed.has(element)) return
      observed.add(element)
      resize.observe(element)
    }
    const read = () => {
      const element = document.querySelector<HTMLElement>(selector)
      // Retain the last position while the next target mounts and the drawer starts moving.
      if (!element) return
      if (!positioned) {
        positioned = true
        const rect = element.getBoundingClientRect()
        if ((stage === 'word' || stage === 'findConnection') && (rect.top < 0 || rect.bottom > window.innerHeight)) {
          element.scrollIntoView({ block: 'nearest', behavior: 'instant' })
        }
      }
      const width = window.innerWidth
      const height = window.innerHeight
      const elements = [element, ...(related ? document.querySelectorAll<HTMLElement>(related) : [])]
        .filter((item, index, all) => all.indexOf(item) === index)
      const boxes: Box[] = []
      for (const item of elements) {
        observe(item)
        const box = viewportBox(item, width, height)
        // The checkmark is clipped separately so its circle can overlap a long sentence.
        if (box && (box.round || boxes.every((area) => area.round || area.right <= box.left || area.left >= box.right ||
          area.bottom <= box.top || area.top >= box.bottom))) boxes.push(box)
      }
      if (!boxes.length && !exploring) return
      let dock = null
      if (exploring) {
        const passage = element.closest('.sentence')?.parentElement ?? null
        const rail = document.querySelector<HTMLElement>('[data-reader-rail]')
        const clue = document.querySelector<HTMLElement>('[data-tutorial-clue]')
        const sheet = clueOpen ? document.querySelector<HTMLElement>('[data-slot="drawer-content"][data-clue]') : null
        observe(passage)
        observe(clue)
        observe(sheet)
        const row = boxes[0]
        if (row) {
          const passageBottom = passage?.getBoundingClientRect().bottom ?? row.bottom
          dock = explorationDock(width, height, row, passageBottom, rail?.getBoundingClientRect(), clue, sheet)
        }
      }
      setTarget((previous) => previous?.stage === stage && previous.width === width && previous.height === height &&
        previous.elements.length === elements.length && elements.every((item, i) => previous.elements[i] === item) &&
        previous.boxes.length === boxes.length && boxes.every((box, i) => sameBox(previous.boxes[i], box)) &&
        sameBox(previous.dock, dock) ? previous : { stage, elements, boxes, dock, width, height })
    }
    function follow() {
      read()
      // The clue drawer translates into place without changing its layout height.
      if (performance.now() - started < 850) frame = requestAnimationFrame(follow)
    }
    follow()
    observe(document.body)
    window.addEventListener('scroll', read, true)
    window.addEventListener('resize', read)
    document.fonts.addEventListener('loadingdone', read)
    return () => {
      cancelAnimationFrame(frame)
      resize.disconnect()
      window.removeEventListener('scroll', read, true)
      window.removeEventListener('resize', read)
      document.fonts.removeEventListener('loadingdone', read)
    }
  }, [stage, selector, related, exploring, clueOpen])
  return target
}

type Props = {
  stage: string; selector: string; related: string; exploring: boolean; clueOpen: boolean; language: Language; title: string; description: string;
  onSkip: () => void; onEscape?: () => void; advance?: { label: string; run: () => void };
}

export function ReaderTutorial({ stage, selector, related, language, title, description, exploring, clueOpen, onSkip, onEscape = onSkip, advance }: Props) {
  const target = useSpotlight(stage, selector, related, exploring, clueOpen)
  const current = target?.stage === stage ? target : null
  const ready = target !== null
  const layer = useRef<HTMLDivElement>(null)
  const content = useRef<HTMLDivElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const escape = useRef(onEscape)
  const [panelHeight, setPanelHeight] = useState(0)
  const [canTravel, setCanTravel] = useState(false)
  const [traveling, setTraveling] = useState(true)
  useLayoutEffect(() => { escape.current = onEscape }, [onEscape])

  useLayoutEffect(() => {
    if (!ready || !panel.current) return
    const element = panel.current
    const measure = () => setPanelHeight(element.offsetHeight)
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(element)
    return () => observer.disconnect()
  }, [ready])

  useLayoutEffect(() => {
    if (!ready) return
    let paint = requestAnimationFrame(() => {
      paint = requestAnimationFrame(() => setCanTravel(true))
    })
    return () => cancelAnimationFrame(paint)
  }, [ready])

  useLayoutEffect(() => {
    if (!exploring) return
    setTraveling(true)
    const timer = window.setTimeout(() => setTraveling(false), travelMs + 50)
    return () => window.clearTimeout(timer)
  }, [exploring])

  useLayoutEffect(() => {
    const element = layer.current
    if (!ready || !element?.showPopover) return
    element.showPopover()
    return () => { element.hidePopover() }
  }, [ready])

  useLayoutEffect(() => {
    const element = layer.current
    if (!ready || !element?.showPopover) return
    if (element.matches(':popover-open') && document.querySelector('[data-slot="drawer-content"][data-open]')) {
      element.hidePopover()
      element.showPopover()
    }
    return bindPersistentLayer(element)
  }, [ready])

  const targets = current?.elements
  useLayoutEffect(() => {
    if (!targets) return
    const active = document.activeElement
    if (active && !targets.some((element) => element.contains(active)) && !panel.current?.contains(active)) {
      content.current?.focus({ preventScroll: true })
    }
    const keepFocus = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopPropagation()
        escape.current()
      }
      if (event.key !== 'Tab' || !panel.current) return
      const parts = targets.flatMap((element) => element.matches(focusable) ? [element] : [...element.querySelectorAll<HTMLElement>(focusable)])
      const items = [...new Set([...panel.current.querySelectorAll<HTMLElement>(focusable), ...parts])]
      const current = items.findIndex((item) => item === document.activeElement)
      const next = current < 0 ? event.shiftKey ? items.length - 1 : 0
        : (current + (event.shiftKey ? -1 : 1) + items.length) % items.length
      event.preventDefault()
      items[next]?.focus({ preventScroll: true })
    }
    document.addEventListener('keydown', keepFocus, true)
    return () => document.removeEventListener('keydown', keepFocus, true)
  }, [targets])

  if (!target) return null
  const { width, height, dock, boxes } = target
  const [primary, ...companions] = boxes
  const { left, top, right, bottom } = primary ?? { left: 0, top: 0, right: width, bottom: 0 }
  const above = top - Math.max(0, ...companions.filter((box) => box.bottom <= top).map((box) => box.bottom)) - 24
  const below = Math.min(height, ...companions.filter((box) => box.top >= bottom).map((box) => box.top)) - bottom - 24
  const placeAbove = above >= 195 || above >= below
  const cardWidth = dock ? dock.right - dock.left : Math.min(380, width - 32)
  const cardLeft = dock ? dock.left : Math.max(16, Math.min(width - cardWidth - 16, (left + right - cardWidth) / 2))
  const availableHeight = dock ? dock.bottom - dock.top : Math.max(90, placeAbove ? above : below)
  const cardTop = dock ? dock.top : placeAbove ? top - 12 - Math.min(panelHeight, availableHeight) : bottom + 12
  const framePath = `M0 0 H${width} V${height} H0 Z`
  const rectanglePaths = boxes.filter((box) => !box.round).map(roundedRect).join(' ')
  const check = boxes.find((box) => box.round)
  const moving = canTravel && (!exploring || traveling)

  return <div ref={layer} popover="manual" data-tutorial-layer=""
    className="pointer-events-none fixed inset-0 m-0 h-full w-full max-w-none overflow-visible border-0 bg-transparent p-0">
    <Dialog open modal={false} closeOnOutsidePress={false}
      onOpenChange={(open) => { if (!open) onEscape() }}>
      <DialogContent inline ref={content} data-reader-tutorial="" lang={language} initialFocus="content" finalFocus="none"
        className="pointer-events-none fixed inset-0 m-0 h-full w-full max-w-none overflow-visible bg-transparent outline-hidden">
        <div className="pointer-events-none fixed inset-0" aria-hidden="true"
          style={check ? { clipPath: `path(evenodd, "${framePath} ${circle(check)}")` } : undefined}>
          <div data-tutorial-scrim="" className="pointer-events-auto fixed inset-0 touch-none bg-[#101711]/72"
            style={{ clipPath: `path(evenodd, "${framePath} ${rectanglePaths}")` }} />
          {boxes.map(({ left, top, right, bottom, round }, index) => (
            <div key={index} data-tutorial-spotlight=""
              className={`fixed ${round ? 'rounded-full' : 'rounded-lg border-2 border-[#ddebdd]/85'}`}
              style={{ left, top, width: right - left, height: bottom - top }} />
          ))}
        </div>
        <div ref={panel} data-tutorial-panel="" data-exploring={exploring || undefined} data-docking={exploring && moving || undefined}
          className={`pointer-events-auto fixed top-0 left-0 grid gap-2 overflow-auto rounded-2xl border border-outline bg-paper p-5 text-ink shadow-2xl data-exploring:gap-1 data-exploring:p-3.5 data-exploring:shadow-sm motion-safe:data-docking:pointer-events-none ${moving ? 'motion-safe:transition-[translate] motion-safe:duration-500 motion-safe:ease-in-out' : ''}`}
          style={{ translate: `${cardLeft}px ${cardTop}px`, width: cardWidth, maxHeight: availableHeight }}>
          <div aria-live="polite" className="grid gap-2">
            <DialogTitle className={`${exploring ? 'text-[19px]' : 'text-[26px]'} leading-tight font-semibold tracking-tight`}>{title}</DialogTitle>
            <DialogDescription className={`${exploring ? 'text-sm' : 'text-[15px]'} leading-relaxed text-muted`}>{description}</DialogDescription>
          </div>
          <div className={`${exploring ? '' : 'mt-2'} -ms-3 flex flex-wrap items-center justify-between gap-1`}>
            <Button className={textButton} onClick={onSkip}>{messages[language].skipTutorial}</Button>
            {advance && <Button className={`${textButton} bg-selection px-4 font-semibold`} onClick={advance.run}>{advance.label}</Button>}
          </div>
        </div>
      </DialogContent>
    </Dialog>
  </div>
}
