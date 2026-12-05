# Web reader

Reserved for the browser rewrite. Suggested starting point: a Vite client app on a separate Cloudflare Workers Static Assets deployment, with no server-side rendering or database of its own.

- Fetch the existing [archive](https://japanese-immersion.rzxx.workers.dev/archive.json) at runtime. It exposes `latest` and an `editions` map from ISO dates to revisioned paths like `/editions/2026-11-26.r7.json`. Resolve the paths against the feed origin, not the web origin.
- Revalidate the archive; immutable edition URLs can be cached. The data Worker sets cross-origin read headers. Let the browser handle HTTP revalidation unless custom conditional requests are needed and verified.
- Keep edition authoring and publishing in `infra/`. The publisher replaces the public data Worker's entire asset set, so deploy the reader to a different Worker. Never bundle local `content/` into the site.
- Reader, archive, kanji, hints and browser-local progress can start client-side. Evaluate offline reads and background reminders separately; don't promise Android's exact reminder behavior from a static site.
