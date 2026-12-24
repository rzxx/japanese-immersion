import { hex, isEditionDate, isSyncKey, progressBatchSize, progressEndpoint } from '../src/progress-schema.ts'

type Statement = {
  bind(...values: string[]): Statement
  all<T>(): Promise<{ results: T[] }>
  run(): Promise<unknown>
}
type Env = {
  PROGRESS?: { prepare(query: string): Statement }
  PROGRESS_LIMIT: { limit(options: { key: string }): Promise<{ success: boolean }> }
}

function reply(body: unknown, status = 200, extraHeaders?: Record<string, string>) {
  return Response.json(body, { status, headers: { 'Cache-Control': 'no-store', ...extraHeaders } })
}

async function uploadedDates(request: Request): Promise<string[] | null> {
  if (request.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase() !== 'application/json' || !request.body) return null
  const reader = request.body.getReader()
  const decoder = new TextDecoder()
  let length = 0
  let body = ''
  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      length += value.byteLength
      if (length > 4096) {
        await reader.cancel()
        return null
      }
      body += decoder.decode(value, { stream: true })
    }
    const dates: unknown = JSON.parse(body + decoder.decode())
    return Array.isArray(dates) && dates.length <= progressBatchSize && dates.every(isEditionDate)
      ? [...new Set(dates)] : null
  } catch {
    return null
  } finally {
    reader.releaseLock()
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (new URL(request.url).pathname !== progressEndpoint) return reply({ error: 'Not found' }, 404)
    if (request.method !== 'GET' && request.method !== 'PUT') {
      return reply({ error: 'Method not allowed' }, 405, { Allow: 'GET, PUT' })
    }
    const authorization = request.headers.get('Authorization')
    const key = authorization?.startsWith('Bearer ') && authorization.slice('Bearer '.length)
    if (!isSyncKey(key)) return reply({ error: 'Invalid authorization' }, 401)
    if (!env.PROGRESS) return reply({ error: 'Sync unavailable' }, 503)
    try {
      // Recovery keys are generated on the client, so rotating keys must not bypass this limit.
      const client = request.headers.get('CF-Connecting-IP') ?? 'local'
      const { success } = await env.PROGRESS_LIMIT.limit({ key: client })
      if (!success) return reply({ error: 'Try again later' }, 429, { 'Retry-After': '60' })
      const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(key))
      const keyHash = hex(new Uint8Array(digest))
      if (request.method === 'GET') {
        const { results } = await env.PROGRESS.prepare(
          'SELECT edition_date FROM completions WHERE key_hash = ? ORDER BY edition_date',
        ).bind(keyHash).all<{ edition_date: string }>()
        return reply(results.map(({ edition_date }) => edition_date))
      }
      const dates = await uploadedDates(request)
      if (!dates) return reply({ error: 'Invalid completed dates' }, 400)
      if (dates.length) {
        await env.PROGRESS.prepare(
          'INSERT OR IGNORE INTO completions (key_hash, edition_date) SELECT ?, value FROM json_each(?)',
        ).bind(keyHash, JSON.stringify(dates)).run()
      }
      return new Response(null, { status: 204, headers: { 'Cache-Control': 'no-store' } })
    } catch {
      return reply({ error: 'Sync unavailable' }, 503)
    }
  },
}
