package com.example.japaneseimmersion

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

internal data class Edition(
    val date: LocalDate,
    val revision: Int,
    val kanji: Kanji,
    val sentences: List<Sentence>,
    val language: HelpLanguage,
) {
    companion object {
        fun read(json: String, language: HelpLanguage): Edition {
            val document = JSONObject(json)
            val kanji = document.getJSONObject("kanji")
            return Edition(
                LocalDate.parse(document.getString("date")),
                document.optInt("revision", 1),
                Kanji(
                    character = kanji.getString("character").also { require(it.isNotEmpty()) },
                    examples = kanji.getJSONArray("examples").objects { example ->
                        KanjiExample(
                            example.getString("word"), example.getString("reading"), example.get("meaning").localized(language),
                            when (example.optString("type")) {
                                "kun" -> KanjiReading.KUN
                                "on" -> KanjiReading.ON
                                else -> null
                            },
                        )
                    },
                    study = kanji.optJSONObject("study")?.let { study ->
                        KanjiStudy(
                            meaning = study.get("meaning").localized(language),
                            onReadings = study.getJSONArray("on").strings(),
                            kunReadings = study.getJSONArray("kun").strings(),
                            strokes = study.getInt("strokes"),
                        )
                    },
                ),
                document.getJSONArray("sentences").objects { readSentence(it, language) }.also { require(it.isNotEmpty()) },
                language,
            )
        }

        private fun readSentence(sentence: JSONObject, language: HelpLanguage): Sentence {
            val parts = sentence.getJSONArray("parts").objects { part ->
                val word = part.getString("text")
                val lookup = part.optJSONObject("lookup")?.let {
                    Lookup(it.optString("reading"), it.get("meaning").localized(language))
                } ?: part.optJSONArray("clues")?.optJSONObject(0)?.let {
                    val reading = it.optString("heading").substringAfter("$word（", "").substringBefore('）')
                    Lookup(reading.takeIf { value -> value.all { kana -> kana in 'ぁ'..'ゖ' } }.orEmpty(), "")
                }
                Part(word, lookup)
            }
            require(parts.isNotEmpty() && parts.all { it.text.isNotEmpty() })
            val connections = sentence.optJSONArray("connections")?.let { array ->
                List(array.length()) { index ->
                    val fragments = array.getJSONArray(index)
                    val items = List(fragments.length(), fragments::get)
                    val clueLanguage = if (items.all { fragment ->
                            (if (fragment is JSONObject) fragment.get("text") else fragment).hasLocale(language)
                        }) language else HelpLanguage.ENGLISH
                    Connection(items.map { fragment ->
                        when (fragment) {
                            is String -> ClueFragment(fragment)
                            is JSONObject -> {
                                val text = fragment.get("text").localized(clueLanguage)
                                val array = fragment.optJSONArray("parts")
                                    ?: return@map ClueFragment(text)
                                val indices = List(array.length(), array::getInt)
                                val entry = fragment.optInt("entry", indices.singleOrNull() ?: -1)
                                require(entry in indices)
                                ClueFragment(text, indices, entry)
                            }
                            else -> error("Invalid connection clue")
                        }
                    }).also { connection ->
                        require(connection.parts.all { it in parts.indices })
                        require(connection.entries.size >= 2)
                        require(connection.entries.all { parts[it].lookup != null })
                    }
                }
            }.orEmpty()
            return Sentence(parts, connections, sentence.get("translation").localized(language))
        }
    }
}

internal data class Kanji(val character: String, val examples: List<KanjiExample>, val study: KanjiStudy?)
internal data class KanjiStudy(
    val meaning: String,
    val onReadings: List<String>,
    val kunReadings: List<String>,
    val strokes: Int,
)
internal enum class KanjiReading { KUN, ON }
internal data class KanjiExample(val word: String, val reading: String, val meaning: String, val type: KanjiReading?)
internal data class Sentence(val parts: List<Part>, val connections: List<Connection>, val translation: String)
internal data class Part(val text: String, val lookup: Lookup?)
internal data class Lookup(val reading: String, val meaning: String)
internal data class Connection(val clue: List<ClueFragment>) {
    val parts: Set<Int> = clue.flatMap { it.parts }.toSet()
    val entries: Set<Int> = clue.mapNotNull { it.entry }.toSet()
}
internal data class ClueFragment(val text: String, val parts: List<Int> = emptyList(), val entry: Int? = null)

private fun <T> JSONArray.objects(read: (JSONObject) -> T): List<T> =
    List(length()) { read(getJSONObject(it)) }

private fun JSONArray.strings(): List<String> = List(length(), ::getString)

private fun Any.localized(language: HelpLanguage): String = when (this) {
    is String -> this
    is JSONObject -> (opt(language.tag) as? String)?.takeIf { it.isNotEmpty() } ?: getString("en")
    else -> error("Invalid help text")
}

private fun Any.hasLocale(language: HelpLanguage): Boolean = when {
    language == HelpLanguage.ENGLISH -> true
    this is String -> none(Char::isLetter)
    this is JSONObject -> (opt(language.tag) as? String)?.isNotEmpty() == true
    else -> false
}
