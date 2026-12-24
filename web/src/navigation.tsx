import { useEffect, useState, type AnchorHTMLAttributes, type MouseEvent } from 'react'
import { isEditionDate } from './edition.ts'

type Route = { page: 'reader' | 'kanji'; date?: string } | { page: 'archive' | 'missing' }

export function readRoute(path: string): Route {
  const segments = path.replace(/\/$/, '').split('/')
  if (segments.length === 1 && !segments[0]) return { page: 'reader' }
  if (segments.length === 2 && segments[1] === 'archive') return { page: 'archive' }
  if (segments.length === 2 && segments[1] === 'kanji') return { page: 'kanji' }
  if (segments[1] === 'read' && isEditionDate(segments[2])) {
    if (segments.length === 3) return { page: 'reader', date: segments[2] }
    if (segments.length === 4 && segments[3] === 'kanji') return { page: 'kanji', date: segments[2] }
  }
  return { page: 'missing' }
}

export const readingUrl = (date: string) => `/read/${date}`
export const kanjiUrl = (date?: string | null) => date ? `${readingUrl(date)}/kanji` : '/kanji'
const navigationEvent = 'japanese-immersion:navigate'

export function useRoute() {
  const [path, setPath] = useState(() => window.location.pathname)
  useEffect(() => {
    const change = () => setPath(window.location.pathname)
    window.addEventListener('popstate', change)
    window.addEventListener(navigationEvent, change)
    return () => {
      window.removeEventListener('popstate', change)
      window.removeEventListener(navigationEvent, change)
    }
  }, [])
  return { path, route: readRoute(path) }
}

export function Link({ href = '/', onClick, ...props }: AnchorHTMLAttributes<HTMLAnchorElement>) {
  function navigate(event: MouseEvent<HTMLAnchorElement>) {
    onClick?.(event)
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.altKey || event.shiftKey) return
    event.preventDefault()
    if (window.location.pathname === href) return
    window.history.pushState(null, '', href)
    window.dispatchEvent(new Event(navigationEvent))
    window.scrollTo(0, 0)
  }
  return <a {...props} href={href} onClick={navigate} />
}
