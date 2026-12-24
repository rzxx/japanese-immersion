import { useCallback, useEffect, useRef, useState } from 'react'
import { hex, isEditionDate, isSyncKey, progressBatchSize, progressEndpoint } from './progress-schema.ts'
import { readStored, storagePrefix, writeStored } from './storage.ts'

const datePrefix = 'read:'
const keyName = 'sync-key'

function storedDates(): Set<string> {
  const dates = new Set<string>()
  try {
    for (let index = 0; index < localStorage.length; index += 1) {
      const name = localStorage.key(index)
      if (!name?.startsWith(storagePrefix + datePrefix)) continue
      const date = name.slice((storagePrefix + datePrefix).length)
      if (isEditionDate(date)) dates.add(date)
    }
  } catch {
    // Storage can be disabled. The in-memory set still tracks progress.
  }
  return dates
}

async function requestProgress(key: string, signal: AbortSignal, dates?: string[]) {
  const headers = new Headers({ Authorization: `Bearer ${key}` })
  if (dates) headers.set('Content-Type', 'application/json')
  const response = await fetch(progressEndpoint, {
    method: dates ? 'PUT' : 'GET', headers, body: dates ? JSON.stringify(dates) : undefined,
    credentials: 'omit', cache: 'no-store', signal,
  })
  if (!response.ok) throw new Error('Progress unavailable')
  if (dates) return []
  const body: unknown = await response.json()
  if (!Array.isArray(body) || !body.every(isEditionDate)) throw new Error('Invalid progress')
  return body
}

export function newSyncKey(): string {
  return hex(crypto.getRandomValues(new Uint8Array(32)))
}

export function useProgress() {
  const [dates, setDates] = useState(storedDates)
  const [key, setKey] = useState(() => {
    const saved: unknown = readStored(keyName, null)
    return isSyncKey(saved) ? saved : null
  })
  const [status, setStatus] = useState<'idle' | 'syncing' | 'synced' | 'error'>('idle')
  const local = useRef(dates)
  const session = useRef<{ key: string; abort: AbortController; known?: Set<string>; busy: boolean; refresh: boolean } | null>(null)

  const addDates = useCallback((incoming: Iterable<string>) => {
    const updated = new Set(local.current)
    for (const date of incoming) {
      if (updated.has(date)) continue
      updated.add(date)
      writeStored(datePrefix + date, true)
    }
    if (updated.size === local.current.size) return
    local.current = updated
    setDates(updated)
  }, [])

  const sync = useCallback(async (refresh = false) => {
    const current = session.current
    if (!current) return
    current.refresh ||= refresh
    if (current.busy) return
    const { key, abort: { signal } } = current
    current.busy = true
    setStatus('syncing')
    try {
      for (;;) {
        if (current.refresh || !current.known) {
          current.refresh = false
          const remote = await requestProgress(key, signal)
          if (signal.aborted) return
          current.known = new Set(remote)
          addDates(remote)
        }
        const pending = [...local.current].filter((date) => !current.known?.has(date)).slice(0, progressBatchSize)
        if (!pending.length) break
        await requestProgress(key, signal, pending)
        if (signal.aborted) return
        for (const date of pending) current.known.add(date)
      }
      setStatus('synced')
    } catch {
      if (!signal.aborted) setStatus('error')
    } finally {
      current.busy = false
    }
  }, [addDates])

  useEffect(() => {
    if (!key) return
    const abort = new AbortController()
    session.current = { key, abort, busy: false, refresh: false }
    void sync()
    const onOnline = () => { void sync(true) }
    window.addEventListener('online', onOnline)
    return () => {
      abort.abort()
      session.current = null
      window.removeEventListener('online', onOnline)
    }
  }, [key, sync])

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === storagePrefix + keyName) {
        const updated: unknown = readStored(keyName, null)
        const nextKey = isSyncKey(updated) ? updated : null
        if (nextKey && session.current?.key === nextKey) return
        session.current?.abort.abort()
        session.current = null
        setStatus('idle')
        setKey(nextKey)
      } else if (event.key?.startsWith(storagePrefix + datePrefix)) {
        const date = event.key.slice((storagePrefix + datePrefix).length)
        if (isEditionDate(date)) addDates([date])
      }
    }
    const onFocus = () => addDates(storedDates())
    window.addEventListener('storage', onStorage)
    window.addEventListener('focus', onFocus)
    return () => {
      window.removeEventListener('storage', onStorage)
      window.removeEventListener('focus', onFocus)
    }
  }, [addDates])

  function record(date: string) {
    if (local.current.has(date)) return
    addDates([date])
    void sync()
  }

  function connect(updated: string | null) {
    if (updated === key) return
    session.current?.abort.abort()
    session.current = null
    writeStored(keyName, updated)
    setStatus('idle')
    setKey(updated)
  }

  return { dates, key, status, record, connect, sync }
}

export type Progress = ReturnType<typeof useProgress>
