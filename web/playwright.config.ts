import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './test/browser',
  use: { baseURL: 'http://127.0.0.1:4175', viewport: { width: 1280, height: 900 }, locale: 'en-US' },
  webServer: {
    command: 'pnpm dev --port 4175 --strictPort',
    url: 'http://127.0.0.1:4175',
  },
})
