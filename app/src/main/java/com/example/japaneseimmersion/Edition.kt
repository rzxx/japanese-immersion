package com.example.japaneseimmersion

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

internal data class Edition(
    val date: LocalDate,
    val revision: Int,
    val kanji: Kanji,
    val sentences: List<Sentence>,
) {
    companion object {
        fun read(json: String): Edition {
            val document = JSONObject(json)
            val kanji = document.getJSONObject("kanji")
            return Edition(
                LocalDate.parse(document.getString("date")),
                document.optInt("revision", 1),
                Kanji(kanji.getString("character"), kanji.getJSONArray("examples").objects { example ->
                    KanjiExample(example.getString("word"), example.getString("reading"), example.getString("meaning"))
                }),
                document.getJSONArray("sentences").objects { sentence ->
                    val parts = sentence.getJSONArray("parts").objects { part ->
                        val word = part.getString("text")
                        val lookup = part.optJSONObject("lookup")?.let {
                            Lookup(it.optString("reading"), it.getString("meaning"))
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
                            Connection(List(fragments.length()) { fragmentIndex ->
                                when (val fragment = fragments.get(fragmentIndex)) {
                                    is String -> ClueFragment(fragment)
                                    is JSONObject -> {
                                        val array = fragment.getJSONArray("parts")
                                        val indices = List(array.length(), array::getInt)
                                        val entry = fragment.optInt("entry", indices.singleOrNull() ?: -1)
                                        require(entry in indices)
                                        ClueFragment(fragment.getString("text"), indices, entry)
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
                    Sentence(parts, connections, sentence.getString("translation"))
                }.also { require(it.isNotEmpty()) },
            )
        }
    }
}

internal data class Kanji(val character: String, val examples: List<KanjiExample>)
internal data class KanjiExample(val word: String, val reading: String, val meaning: String)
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
