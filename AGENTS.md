# JapaneseImmersion content and reader

Each edition is a short Japanese piece plus a daily kanji. A beginner can enter with little vocabulary and work out the piece through word lookups and relationships in the text.

Save each piece as `content/YYYY-MM-DD.json` using its edition date. The app builds the tappable heading from that date.

## Choose the daily kanji

- Use a short English meaning and common example words with precise glosses. A pair like `減る` and `減らす` can show the distinction directly. Keep the daily kanji screen in dictionary format. Skip usage paragraphs and explanations of the reading labels.
- Check the Japanese readings and stroke count against a kanji dictionary. Put common readings in `kanji.study.kun` and `kanji.study.on`. Use an empty list when one type has no relevant reading. Label each example with the reading type the character uses in that word and include the word’s full kana reading and gloss.

## Write the help in this order

1. **Segment the Japanese.** Rejoining the parts must reproduce the piece exactly. Keep the writing of a single word or inflected form together. Split adjacent words and particles, including kana-only words. Read through every tap target once.
2. **Give every word a safe first lookup.** Put the reading, a short dictionary sense, and any useful form label in `lookup`. Keep the definition specific to the selected word. For an inflected word, a base sense and compact form label often read better than a translated phrase. Simple lines may become clear after a few lookups.
3. **Add a connection only when there is a relationship worth explaining.** Say what the parts do together in this sentence. Use the smallest spans needed. Mark each role with a separate English phrase tied to its Japanese span. Use `entry` on a multi-part span to name the word that opens that role. The same connection is available from each entry.
4. **Review for spoilers.** Read the clue as someone who has opened none of the neighboring words. The clue can identify a role such as “the action” or “who the quote is for.” The meaning of a neighboring content word belongs in that word’s lookup. Keep the complete English sentence in `translation`, which the reader reveals after a sentence long-press and an explicit tap.

## Examples from the first edition

- In `このバグ`, keep `この` and `バグ` separate. “**This** points to **the thing right after it**” connects the parts. The English phrases carry the same colors as their Japanese spans.
- In `バグを直して`, “**This particle** marks **the thing affected** by **the action that follows**” shows three roles. “The thing the speaker wants to fix” gives away the verb.
- In `AIに`, “**This particle** marks **who the quote is for**” is enough. “Follow the sentence to the verb after the quote” adds a destination without explaining a relationship. Leave that verb out of this clue. The quotation connection can explain its role separately.
- `直った` can use “To get fixed · past form of 直る.” Keep the intransitive meaning accurate and let the reader connect it to the topic.

## Before an edition ships

- Run `pnpm validate:content` from `worker`. This checks tap targets and color mappings and flags common spoiler and navigation-copy mistakes. It also runs as part of `pnpm check`, and the local seed rejects invalid content.
- Read each clue with its highlights in the reader. For every colored span, ask what the phrase tells the reader about that span. Drop any span whose only purpose is to send the reader somewhere else. Review the Japanese, the English, and the spoiler boundary directly.
- Increment the edition's `revision` when correcting a published or bundled piece so installations with a cached copy pick up the correction.
- Keep guidance or fixtures for a recurring failure here or in the validation tests, so later editions can catch it before review.
