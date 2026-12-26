# Japanese Immersion

A daily Japanese reader with tappable word lookups, grammar clues, and one kanji.

[Read today's edition](https://japanese-immersion-web.rzxx.workers.dev/) · [Browse the archive](https://japanese-immersion-web.rzxx.workers.dev/archive)

| Path | What lives there |
| --- | --- |
| `android/` | Native Compose app and Gradle wrapper. Open this folder in Android Studio. |
| `infra/` | Cloudflare D1 migrations, queue commands, validation, and edition publisher. |
| `web/` | Responsive browser reader and optional cross-device reading history. |

## Development

- For Android, use JDK 21 and SDK Platform 37.1. In `android/`, run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` (Windows users can run `gradlew.bat`).
- For the web reader and publisher, use Node.js 26 and the pnpm version pinned in the root manifest. Run `pnpm install --frozen-lockfile` and `pnpm check`. Start the reader with `pnpm --dir web dev`. See the [web guide](web/README.md) for browser tests and local sync.
- For content, read [the authoring guide](docs/authoring-editions.md). Run `pnpm validate:content` from the root to validate drafts in `content/`. Put only synthetic examples in Git.

## Releases

GitHub Actions checks pull requests and pushes to `main` using synthetic content and local databases. Cloudflare Workers Builds handles web deployment separately. The [release guide](docs/releases.md) covers the web Worker, optional progress sync, and signed Android APKs.

## Try the queue locally

From the repository root, copy `infra/test/fixtures/sample-edition.json` to `content/2000-01-01.json` (create the folder if needed). Then:

```sh
cd infra
pnpm db:migrate:local
pnpm db:queue --date 2000-01-01
pnpm dev:public
```

Open `http://127.0.0.1:8787/archive.json` and follow the edition path. Do not send the fixture to the live queue.

The private Cloudflare publisher sends eligible D1 rows to the public data Worker at midnight UTC. Use `--remote` only for an explicitly approved real edition. Never put Cloudflare or Android signing credentials in the repo.

## License

The project's original software and documentation are licensed under [MIT](LICENSE). This grant excludes editions delivered by the live feed. Third-party components retain their own licenses, including the [font licenses](web/public/font-licenses.txt).
