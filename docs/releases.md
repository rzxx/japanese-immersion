# Release guide

The browser and Android app read the same public archive. The browser ships as static files on a separate Cloudflare Worker. Only `/api/*` runs the web Worker's API code. Sync is optional and works between browsers. Android keeps its own local data.

## Before opening a repository

- Review the branches, tags, commit authors, email addresses, commit messages and files that will become public. Use a fresh repository and push only the reviewed branch as `main` when keeping an old repository private. A mirror push can include private refs.
- Run `gitleaks git --redact --log-opts=HEAD .` and inspect `git status --short --untracked-files=all`. A clean scan cannot guarantee that all personal information is absent. The public feed hostname and GitHub handle are intentionally visible.
- Protect `main` and release tags, require review for workflow changes, and enable GitHub secret scanning and push protection where available. Decide what reuse rights to grant before adding a project license. Font notices ship with the reader.
- Keep both release switches unset until the checks have passed on GitHub. Use **repository variables** for switches and **environment secrets** for credentials. Keep the two environments separate. Avoid storing signing material or deploy tokens as repository-wide secrets.

## Web production

The [checks workflow](../.github/workflows/checks.yml) scans history, checks the workspace and runs the browser suite against local Wrangler and D1. It never queues editions or deploys the data Worker. Changes to the web app, workspace dependency files or this workflow can trigger deployment after checks on `main`.

1. Create a dedicated D1 database called `japanese-immersion-progress`. Keep the existing editions database and publisher separate. The tracked `web/wrangler.jsonc` contains a local placeholder. Confirm that rate limit namespace `47821` is unused by other limiters in the account.
2. From `web/`, set `PROGRESS_DATABASE_ID` in the shell to the new UUID and run `pnpm config:production`. This writes an ignored `.env.web.jsonc`. With Wrangler signed into the intended account, review the migration, then run `pnpm exec wrangler d1 migrations apply PROGRESS --remote --config .env.web.jsonc`. Apply future compatible migrations separately before deploying code that depends on them. CI has no remote migration step.
3. Create the GitHub environment `web-production` restricted to the `main` branch. Set `PROGRESS_DATABASE_ID`, `CLOUDFLARE_ACCOUNT_ID` and `CLOUDFLARE_API_TOKEN` as secrets there. Use a dedicated [Workers deploy token](https://developers.cloudflare.com/workers/ci-cd/external-cicd/github-actions/) scoped to the target account. Review its permissions carefully because Workers edit access can cover other Workers in the account. Never reuse the publisher token.
4. Set the repository variable `ENABLE_WEB_DEPLOY` to `true`. For the first release, run **Checks** on `main` with **Deploy the web reader** selected. Future eligible pushes deploy automatically. To pause deployments, clear the switch.
5. Verify the archive, a direct reading URL, and sync between two browser profiles using a disposable recovery key. For a rollback, pause deployment and restore a previous compatible web Worker version or revert the code. This leaves D1 data in place.

The sync API stores a hash of the recovery key and completed dates. Anyone with the key can read and add dates. Disconnecting leaves local dates and server history intact. There is no server-side deletion or key recovery flow. The [rate limiter](https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/) allows about 30 authenticated requests per minute per client IP at each Cloudflare location. Shared networks can hit this limit, and distributed traffic can still exhaust quotas. Monitor Worker requests and D1 usage.

## Android APKs

The [Android workflow](../.github/workflows/android.yml) runs on Android, shared fixture and workflow changes. It uses a Linux runner, JDK 21, Gradle caching and JVM tests without an emulator. Release signing runs in a separate job with no source checkout.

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
