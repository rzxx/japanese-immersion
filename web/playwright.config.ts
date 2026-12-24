import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './test/browser',
  use: { baseURL: 'http://127.0.0.1:4175', viewport: { width: 1280, height: 900 }, locale: 'en-US' },
  webServer: {
    command: 'pnpm exec wrangler d1 migrations apply PROGRESS --local --persist-to .wrangler/test-state && pnpm exec wrangler dev --local --ip 127.0.0.1 --port 4175 --persist-to .wrangler/test-state',
    url: 'http://127.0.0.1:4175',
  },
})
