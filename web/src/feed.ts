import { isEditionDate, readEdition, type Edition } from './edition.ts'
import { readStored, writeStored } from './storage.ts'

const origin = new URL(import.meta.env?.VITE_EDITION_FEED ?? 'https://japanese-immersion.rzxx.workers.dev')
const archiveUrl = new URL('/archive.json', origin)
const editionCache = 'japanese-immersion-editions-v1'
export type Archive = { latest: string | null; editions: Record<string, string> }

export function readArchive(value: unknown): Archive {
  if (!value || typeof value !== 'object' || !('latest' in value) || !('editions' in value)) {
    throw new Error('Invalid archive')
  }
  const { latest, editions } = value
  if (!editions || typeof editions !== 'object' || Array.isArray(editions)) throw new Error('Invalid archive')
  const paths: Archive['editions'] = {}
  for (const [date, pathname] of Object.entries(editions)) {
    if (!isEditionDate(date) || typeof pathname !== 'string' ||
      !new RegExp(`^/editions/${date}\\.r([1-9]\\d*)\\.json$`).test(pathname)) throw new Error('Invalid edition path')
    paths[date] = pathname
  }
  if (latest === null ? Object.keys(paths).length > 0 : !isEditionDate(latest) || !paths[latest]) {
    throw new Error('Invalid latest edition')
  }
  return { latest: latest as string | null, editions: paths }
}

export function storedArchive(): Archive | null {
  try {
    return readArchive(readStored(`archive:${archiveUrl.href}`, null))
  } catch {
    return null
  }
}

export async function fetchArchive(signal: AbortSignal): Promise<Archive> {
  const response = await fetch(archiveUrl, { cache: 'no-cache', signal, credentials: 'omit' })
  if (!response.ok) throw new Error('Archive unavailable')
  const archive = readArchive(await response.json())
  writeStored(`archive:${archiveUrl.href}`, archive)
  return archive
}

export async function fetchEdition(path: string, signal: AbortSignal): Promise<Edition> {
  const url = new URL(path, origin)
  const match = /^\/editions\/(\d{4}-\d{2}-\d{2})\.r([1-9]\d*)\.json$/.exec(url.pathname)
  if (url.origin !== origin.origin || !match || url.search || url.hash) throw new Error('Invalid edition path')
  const read = async (response: Response) => {
    if (!response.ok) throw new Error('Edition unavailable')
    const edition = readEdition(await response.json())
    if (edition.date !== match[1] || edition.revision !== Number(match[2])) throw new Error('Edition mismatch')
    return edition
  }
  const cache = await globalThis.caches?.open(editionCache).catch(() => undefined)
  const stored = await cache?.match(url.href).catch(() => undefined)
  if (stored) {
    try { return await read(stored) } catch { await cache?.delete(url.href).catch(() => undefined) }
  }
  const response = await fetch(url, { signal, credentials: 'omit' })
  const copy = cache && response.clone()
  const edition = await read(response)
  if (copy) await cache.put(url.href, copy).catch(() => undefined)
  return edition
}
