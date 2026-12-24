import { randomBytes } from 'node:crypto'
import { expect, test } from '@playwright/test'

const endpoint = '/api/progress'
const credentials = () => ({ Authorization: 'Bearer ' + randomBytes(32).toString('hex') })

test('the Worker serves deep links, isolates histories and merges dates idempotently in local D1', async ({ request }) => {
  const page = await request.get('/read/2000-01-01/kanji')
  expect(page.headers()['content-security-policy']).toContain("script-src 'self'")
  expect(await page.text()).toContain('id="root"')

  const headers = credentials()
  for (const data of [['2000-01-02'], ['2000-01-02', '2000-01-01', '2000-01-01']]) {
    expect((await request.put(endpoint, { headers, data })).status()).toBe(204)
  }
  const result = await request.get(endpoint, { headers })
  expect(result.headers()['cache-control']).toBe('no-store')
  expect(await result.json()).toEqual(['2000-01-01', '2000-01-02'])
  expect(await (await request.get(endpoint, { headers: credentials() })).json()).toEqual([])
})

test('the progress API rejects invalid requests without storing partial data', async ({ request }) => {
  const headers = credentials()
  expect((await request.get(endpoint)).status()).toBe(401)
  expect((await request.get(endpoint, { headers: { Authorization: 'Bearer invalid' } })).status()).toBe(401)
  expect((await request.post(endpoint, { headers })).status()).toBe(405)
  expect((await request.get('/api/unknown')).status()).toBe(404)
  for (const data of [['2000-01-01', '2000-02-31'], Array(101).fill('2000-01-01'), ['x'.repeat(4096)]]) {
    expect((await request.put(endpoint, { headers, data })).status()).toBe(400)
  }
  expect(await (await request.get(endpoint, { headers })).json()).toEqual([])
})
