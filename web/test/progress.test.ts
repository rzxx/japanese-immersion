import assert from 'node:assert/strict'
import { test } from 'node:test'
import worker from '../worker/index.ts'

test('the limiter rejects excess requests before accessing D1, even across distinct recovery keys', async () => {
  const clients: string[] = []
  const env = {
    PROGRESS_LIMIT: { async limit({ key }: { key: string }) { clients.push(key); return { success: false } } },
    PROGRESS: { prepare(): never { throw new Error('Unexpected D1 query') } },
  }
  for (const key of ['a', 'b']) {
    const request = new Request('https://reader.invalid/api/progress', {
      headers: { Authorization: 'Bearer ' + key.repeat(64), 'CF-Connecting-IP': '192.0.2.1' },
    })
    const result = await worker.fetch(request, env)
    assert.equal(result.status, 429)
    assert.equal(result.headers.get('Retry-After'), '60')
  }
  assert.deepEqual(clients, ['192.0.2.1', '192.0.2.1'])
})
