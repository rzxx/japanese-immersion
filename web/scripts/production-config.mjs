import { readFileSync, writeFileSync } from 'node:fs'

const config = JSON.parse(readFileSync(new URL('../wrangler.jsonc', import.meta.url), 'utf8'))
const id = process.env.PROGRESS_DATABASE_ID
if (!id || !/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id) || id.startsWith('00000000-0000-0000-0000-')) {
  throw new Error('Set PROGRESS_DATABASE_ID to the UUID of the separate progress database.')
}
const database = config.d1_databases.find(({ binding }) => binding === 'PROGRESS')
if (config.name !== 'japanese-immersion-web' || database?.database_name !== 'japanese-immersion-progress') {
  throw new Error('Unexpected web Worker or progress database configuration.')
}
database.database_id = id
writeFileSync(new URL('../.env.web.jsonc', import.meta.url), JSON.stringify(config, null, 2) + '\n', { mode: 0o600 })
