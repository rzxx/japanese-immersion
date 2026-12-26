# Release guide

The browser and Android app read the same public archive. The browser ships as static files on a separate Cloudflare Worker. Only `/api/*` runs the web Worker's API code. Sync is optional and works between browsers. Android keeps its own local data.

## Before opening a repository

- Review branches, tags, commit authors, email addresses, commit messages, pull requests and files that will become public. When reusing an existing repository, replace only `main` while private, with an explicit `--force-with-lease` tied to the reviewed remote commit. Verify the remote history before changing visibility. A mirror push can include private refs.
- A rewrite can leave old commits accessible through [cached views, forks or pull requests](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository). Keep the original repository private and use a separate public repository if that residual exposure is unacceptable.
- Run `gitleaks git --redact --log-opts=HEAD .` and inspect `git status --short --untracked-files=all`. A clean scan cannot guarantee that all personal information is absent. The public feed hostname and GitHub handle are intentionally visible.
- Protect `main` and release tags, require review for workflow changes, and enable GitHub secret scanning and push protection where available.
- Keep both release switches unset until the checks have passed on GitHub. Use **repository variables** for switches and **environment secrets** for credentials. Keep the two environments separate. Avoid storing signing material or deploy tokens as repository-wide secrets.

## Automated checks

Every job requires a public repository. Private events can show skipped workflows without starting a runner. After changing visibility, run **Checks** with deployment unchecked and **Android** manually on `main`. A change of visibility does not replay skipped pushes.

On public pull requests and pushes to `main`, both workflows run even for documentation changes.

- [Checks](../.github/workflows/checks.yml) scans history for secrets and private file paths, checks dependencies for high and critical advisories, validates synthetic editions, tests publisher and reader code, and runs type checks and publisher lint and formatting checks. It applies local D1 migrations, exercises the built reader and sync API in Playwright, then runs a Wrangler deployment dry run.
- [Android](../.github/workflows/android.yml) builds debug and unsigned release APKs and runs JVM unit tests and Android lint on Linux with JDK 21. It uses Gradle caching and needs no emulator.

## Web production

Changes to the web app, workspace dependency files or the Checks workflow can trigger deployment after that workflow passes on `main`. Android checks run independently. CI never queues editions or deploys the data Worker.

1. Create a dedicated D1 database called `japanese-immersion-progress`. Keep the existing editions database and publisher separate. The tracked `web/wrangler.jsonc` contains a local placeholder. Confirm that rate limit namespace `47821` is unused by other limiters in the account.
2. From `web/`, set `PROGRESS_DATABASE_ID` in the shell to the new UUID and run `pnpm config:production`. This writes an ignored `.env.web.jsonc`. With Wrangler signed into the intended account, review the migration, then run `pnpm exec wrangler d1 migrations apply PROGRESS --remote --config .env.web.jsonc`. Apply future compatible migrations separately before deploying code that depends on them. CI has no remote migration step.
3. If the web Worker does not exist yet, create it once from `web/` with `pnpm run deploy` using an authorized Wrangler login and the progress UUID above. The URL is `https://japanese-immersion-web.<account-subdomain>.workers.dev`.
4. Create the GitHub environment `web-production` restricted to the `main` branch. Set `PROGRESS_DATABASE_ID`, `CLOUDFLARE_ACCOUNT_ID` and `CLOUDFLARE_API_TOKEN` as secrets there. Give a dedicated account API token the [Workers Editor role](https://developers.cloudflare.com/workers/authorization/workers/) scoped to the existing `japanese-immersion-web` Worker only. Deploying with an existing D1 binding needs no direct D1 permissions. Never reuse the publisher token.
5. Set the repository variable `ENABLE_WEB_DEPLOY` to `true`. To verify the integration, run **Checks** on `main` with **Deploy the web reader** selected. Future eligible pushes deploy automatically. To pause deployments, clear the switch.
6. Verify the archive, a direct reading URL, and sync between two browser profiles using a disposable recovery key. For a rollback, pause deployment and restore a previous compatible web Worker version or revert the code. This leaves D1 data in place.

The sync API stores a hash of the recovery key and completed dates. Anyone with the key can read and add dates. Disconnecting leaves local dates and server history intact. There is no server-side deletion or key recovery flow. The [rate limiter](https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/) allows about 30 authenticated requests per minute per client IP at each Cloudflare location. Shared networks can hit this limit, and distributed traffic can still exhaust quotas. Monitor Worker requests and D1 usage.

## Android APKs

Release signing runs in a separate job with no source checkout. For a new release key, use a dedicated keystore and a public project identity. The signing certificate is embedded in every APK. Avoid personal names and addresses in its fields.

1. Keep the permanent signing key backed up offline. For existing installations, use the original signing key. A debug-signed installation cannot be updated in place with a different key. Keep `com.example.japaneseimmersion` unchanged.
2. Create the GitHub environment `android-release` restricted to tags matching `android-v*`. Restrict who can create those tags. Add a required reviewer for signing where available. Store these secrets only in that environment.

   | Secret | Value |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | Base64 of the release keystore |
   | `ANDROID_STORE_PASSWORD` | Keystore password |
   | `ANDROID_KEY_ALIAS` | Signing key alias |
   | `ANDROID_KEY_PASSWORD` | Key password, even if identical to the store password |

3. Set the repository variable `ENABLE_ANDROID_RELEASES` to `true` when ready. Increase `versionCode` for each update and set `versionName` in [the app build file](../android/app/build.gradle.kts). Merge and verify checks on `main`.
4. Push an `android-v<versionName>` tag on the checked commit only when releasing. For the current version the tag would be `android-v0.1`. The workflow verifies ancestry and version, builds the unsigned APK, signs it with [apksigner](https://developer.android.com/tools/apksigner), verifies the signature and attaches the signed APK and SHA-256 checksum to a GitHub Release. The intermediate unsigned artifact expires after one day. There is no Play Store upload.

Compare the certificate fingerprint in the first release log with the trusted signing certificate. Preserve that fingerprint and the key for subsequent updates.
