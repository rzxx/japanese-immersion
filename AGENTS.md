# Japanese Immersion

- Work in `android/` (standalone Android Studio project), `infra/` (edition validation, D1, publishing), or `web/` (future browser client) as applicable.
- For edition work, start with [the authoring guide](docs/authoring-editions.md) and [the synthetic fixture](infra/test/fixtures/sample-edition.json). Run `pnpm validate:content` on local drafts. Never commit real edition JSON, drafts, credentials, or generated assets.
- If real examples are helpful, fetch only as needed: start with [the published archive](https://japanese-immersion.rzxx.workers.dev/archive.json), then get recent edition paths from its `editions` map. No Cloudflare auth or D1 access is needed for this.
- Keep production queueing, correction and deployment separate from checks. Use local D1 for verification. A fresh cloud task should be able to run tests without real editions or secrets.
- Keep the current archive paths, revision semantics, and Android package ID compatible unless asked to change them.
