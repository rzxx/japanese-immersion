# Japanese Immersion

A daily Japanese reader with tappable word lookups, grammar clues, and one kanji.

| Path | What lives there |
| --- | --- |
| `android/` | Existing native Compose app and Gradle wrapper. Open this folder in Android Studio. |
| `infra/` | Cloudflare D1 migrations, queue commands, validation, and edition publisher. |
| `web/` | Notes for the future browser reader. No web framework or deploy yet. |
| `content/` | Gitignored working copies of real editions. Create locally when needed. |

## Development

- Android: open `android/` with the Android SDK requested in `android/app/build.gradle.kts`. From that directory run `./gradlew :app:assembleDebug :app:lintDebug` (Windows: `gradlew.bat`). The existing application ID and public edition URL are unchanged.
- Infra: use Node.js 26 and the pnpm version pinned in the root manifest. Run `pnpm install --frozen-lockfile`, then `pnpm check`. The tests use tracked synthetic data and mocked Cloudflare publishing; they do not need secrets or edition downloads.
- Content: read [the authoring guide](docs/authoring-editions.md). Run `pnpm validate:content` from the root to validate drafts in `content/`. Put only synthetic examples in Git.

## Try the queue locally

From the repository root, copy `infra/test/fixtures/sample-edition.json` to `content/2000-01-01.json` (create the folder if needed). Then:

```sh
cd infra
pnpm db:migrate:local
pnpm db:queue --date 2000-01-01
pnpm dev:public
```

Open `http://127.0.0.1:8787/archive.json` and follow the edition path. Do not send the fixture to the live queue.

Production is separate: the existing private Cloudflare Worker publishes eligible D1 rows at midnight UTC to the existing public data Worker. The repository move does not require migrating D1, redeploying a Worker, rotating secrets, or rebuilding Android. Use `--remote` only for an explicitly approved real edition. Never put Cloudflare or Android signing credentials in the repo.
