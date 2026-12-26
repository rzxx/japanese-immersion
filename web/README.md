# 日本語にひたる on the web

Run `pnpm install --frozen-lockfile` at the repository root. Start Vite with `pnpm dev` from `web/`. To check the production build in another terminal, run the following from `web/`.

```sh
pnpm check
pnpm exec playwright install chromium
pnpm test:browser
```

The Vite app opens the latest [published reading](https://japanese-immersion.rzxx.workers.dev/archive.json) at `/`. Each date has a shareable `/read/YYYY-MM-DD` URL and a `/read/YYYY-MM-DD/kanji` page. The archive is at `/archive`. `VITE_EDITION_FEED` can point at a different feed origin when developing against the local publisher. The archive is revalidated over HTTP, and opened editions are cached by their full revisioned URL. The tests use the shared synthetic fixture and run without production credentials or edition drafts.

Tailwind styles the reader using the Android app's palette and layout. Vercel UI SDK handles the dialogs, clue sheets, and responsive language select. The first reading includes a spotlight tutorial on the actual passage. Replay it from Settings. UI SDK's usage docs are in `node_modules/@ui-sdk/react/docs/llms.txt`.

Inter is self-hosted from the [official Inter v4.1 release](https://github.com/rsms/inter/releases/tag/v4.1). The app uses the tagged `docs/font-files/InterVariable.woff2` file and Noto Sans JP for Japanese glyphs. Both font notices ship at `/font-licenses.txt`.

The header, Settings and language menu use the Japanese text in [src/uiText.ts](src/uiText.ts). Vite automatically builds the inline Noto Sans JP subsets from those same strings, using Regular for `uiLabels` and SemiBold for `uiEmphasis`. The header uses both faces, so opening Settings needs no extra font requests. The passage and any characters outside the subsets use the full Fontsource family.

## Reading history

The reader saves completed dates in the browser. Revealed sentences stay in the current browser session and are tracked per revision. To sync completed dates, open settings and create a recovery key or connect with an existing key. Copy the key to another device and connect there to merge both histories. Treat the recovery key like a password. It gives access to that history, and the service stores its SHA-256 hash in place of the key.

To run the progress API alongside the production frontend build locally, use Wrangler with its local D1 database.

```sh
pnpm build
pnpm db:migrate:local
pnpm dev:worker
```

## Deployment

Cloudflare Workers Builds deploys [the live reader](https://japanese-immersion-web.rzxx.workers.dev/) from `main` when files under `web/` or the root workspace manifests and lockfile change. Check the GitHub Actions results before merging. Pull requests use local D1 in CI, with production preview builds disabled.

The `japanese-immersion-web` Worker serves the Vite build with SPA routing and handles `/api/progress`. The publishing Worker owns the edition feed independently. Follow the [release guide](../docs/releases.md) for D1 setup and deployment. Keep the local placeholder ID in the tracked config.
