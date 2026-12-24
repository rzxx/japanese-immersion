# JapaneseImmersion content and reader

Each edition is a short Japanese piece plus a daily kanji. A beginner can enter with little vocabulary and work out the piece through word lookups and relationships in the text.

Use familiar icons, grouping, and visible selection states so beginners can navigate without reading every Japanese label.

Save each piece as `content/YYYY-MM-DD.json` from the repository root using its edition date. This is a gitignored working directory; do not commit real editions or put them in the tracked test fixtures. The app builds the tappable heading from that date.

Keep Japanese text, readings, and clue spans shared. Use `{"en":"…","ru":"…"}` for localized meanings, translations, and relationship text. For a connector without a highlight, use `{"text":{"en":"…","ru":"…"}}`. Plain strings are English defaults. Translate a relationship as a whole, keeping the same marked roles. Review both languages for spoilers.

## Choose the daily kanji

- Use short English and Russian meanings and common example words with precise glosses. A pair like `減る` and `減らす` can show the distinction directly. Keep the daily kanji screen in dictionary format. Skip usage paragraphs and explanations of the reading labels.
- Check the Japanese readings and stroke count against a kanji dictionary. Put common readings in `kanji.study.kun` and `kanji.study.on`. Use an empty list when one type has no relevant reading. Label each example with the reading type the character uses in that word and include the word’s full kana reading and gloss.

## Write the help in this order

1. **Segment the Japanese.** Rejoining the parts must reproduce the piece exactly. Keep the writing of a single word or inflected form together. Split adjacent words and particles, including kana-only words. Read through every tap target once.
2. **Give every word a safe first lookup.** Put the reading, a short dictionary sense, and any useful form label in `lookup`. Keep the definition specific to the selected word. For an inflected word, a base sense and compact form label often read better than a translated phrase. Simple lines may become clear after a few lookups.
3. **Add connections for grammar the reader needs to piece together.** Give every particle in every sentence a connection where it is a selectable entry and its role in that sentence is explained. If particles occur together, explain what each adds. Mark what the particle attaches to and, when it clarifies the relationship, the verb or clause it connects to. For other words, add a connection when there is a relationship worth explaining. Use the smallest spans needed. In each language, mark each role with a separate phrase tied to its Japanese span. Use `entry` on a multi-part span to name the word that opens that role. The same connection is available from each entry.
4. **Review for spoilers.** Read the clue as someone who has opened none of the neighboring words. The clue can identify a role such as “the action” or “who the quote is for.” The meaning of a neighboring content word belongs in that word’s lookup. Keep the complete sentence translations in `translation`, which the reader reveals after a sentence long-press and an explicit tap.

## Examples of useful clues

- In `このバグ`, keep `この` and `バグ` separate. “**This** points to **the thing right after it**” connects the parts. The English phrases carry the same colors as their Japanese spans.
- In `バグを直して`, “**This particle** marks **the thing affected** by **the action that follows**” shows three roles. “The thing the speaker wants to fix” gives away the verb.
- In `AIに`, “**This particle** marks **who the quote is for**” is enough. “Follow the sentence to the verb after the quote” adds a destination without explaining a relationship. Leave that verb out of this clue. The quotation connection can explain its role separately.
- `直った` can use “To get fixed · past form of 直る.” Keep the intransitive meaning accurate and let the reader connect it to the topic.

## Before an edition ships

- Run `pnpm validate:content` from `infra/`. This checks tap targets and color mappings and flags common spoiler and navigation-copy mistakes. It also runs as part of `pnpm check`, and the local seed rejects invalid content.
- Read each clue with its highlights in the reader. For every colored span, ask what the phrase tells the reader about that span. Drop any span whose only purpose is to send the reader somewhere else. Review the Japanese, both help languages, and the spoiler boundary directly.
- Increment the edition's `revision` when correcting a published piece so installations with a cached copy pick up the correction.
- Keep guidance or fixtures for a recurring failure here or in the validation tests, so later editions can catch it before review.

## Publish an edition

- Use `pnpm db:queue --date YYYY-MM-DD --remote` from `infra/` to queue a verified edition in the configured live D1 database. The default release is midnight UTC on the edition date. Use `--release-at` with an ISO timestamp to set when it becomes eligible. It ships on the next scheduled run at or after that time. Omit `--remote` for local D1.
- The private publisher runs daily at midnight UTC. It deploys the new edition and updated archive together. Keep an existing revision's file immutable and increment the revision for any correction.
- To publish a correction immediately, queue the revised file, then run `pnpm public:correct --date YYYY-MM-DD` from `infra/`. The command uses your Wrangler login and publishes eligible newer revisions of that already-published date. It shares the scheduled publisher's lock and keeps other editions on their release schedule.
- Use `content/` for local working copies and D1 for approved queued editions. Save drafts you need across cloud tasks in private storage separately. Android gets editions from the public archive and saves opened days in its local cache. The reader defaults to the latest published edition. The release schedule uses UTC.
- Local checks use the tracked Wrangler configs with placeholder IDs. For a local preview, queue editions without `--remote`, then run `pnpm dev:public` to serve editions due as of the local clock.
- Remote queueing, corrections and `pnpm public:prepare` use the ignored `infra/.env.publisher.jsonc`. Restore that file from private configuration on a new publishing machine. Keep credentials in Wrangler's login or secret store.
- For a separate environment only, copy the two Wrangler configs to `.env.publisher.jsonc` and `.env.public.jsonc` in `infra/`. Set `account_id` in both, plus the publisher's account variable, D1 ID and public Worker name. Use the matching `--config` on every remote Wrangler command. Apply migrations and queue the initial editions. Build the public archive with `pnpm public:prepare` and deploy the public config once to establish the public URL. Set the publisher's `CLOUDFLARE_API_TOKEN` Worker secret, deploy the publisher config and set Android's `editionApiUrl` to the public origin.
