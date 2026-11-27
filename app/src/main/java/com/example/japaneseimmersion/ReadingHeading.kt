package com.example.japaneseimmersion

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private val japaneseMonths = listOf(
    "いちがつ", "にがつ", "さんがつ", "しがつ", "ごがつ", "ろくがつ",
    "しちがつ", "はちがつ", "くがつ", "じゅうがつ", "じゅういちがつ", "じゅうにがつ",
)

private val japaneseDays = listOf(
    "ついたち", "ふつか", "みっか", "よっか", "いつか", "むいか", "なのか", "ようか", "ここのか", "とおか",
    "じゅういちにち", "じゅうににち", "じゅうさんにち", "じゅうよっか", "じゅうごにち",
    "じゅうろくにち", "じゅうしちにち", "じゅうはちにち", "じゅうくにち", "はつか",
    "にじゅういちにち", "にじゅうににち", "にじゅうさんにち", "にじゅうよっか", "にじゅうごにち",
    "にじゅうろくにち", "にじゅうしちにち", "にじゅうはちにち", "にじゅうくにち", "さんじゅうにち",
    "さんじゅういちにち",
)

internal fun readingHeading(date: LocalDate, language: HelpLanguage): Sentence {
    fun help(en: String, ru: String): String = if (language == HelpLanguage.RUSSIAN) ru else en
    val day = date.dayOfMonth
    val formatted = date.format(DateTimeFormatter.ofPattern(help("MMMM d", "d MMMM"), language.locale))
    return Sentence(
        parts = listOf(
            Part("${date.monthValue}月", Lookup(
                japaneseMonths[date.monthValue - 1], date.month.getDisplayName(TextStyle.FULL_STANDALONE, language.locale),
            )),
            Part("${day}日", Lookup(japaneseDays[day - 1], help("Day $day of the month.", "$day-е число месяца."))),
            Part("の", Lookup("", help("Links a noun or phrase to a noun.", "Связывает слово или оборот с существительным."))),
            Part("読みもの", Lookup("よみもの", help("Something to read.", "Текст для чтения."))),
        ),
        connections = listOf(
            Connection(listOf(
                ClueFragment(help("This particle", "Эта частица"), listOf(2), 2),
                ClueFragment(help(" links ", " связывает ")),
                ClueFragment(help("the date", "дату"), listOf(0, 1), 1),
                ClueFragment(help(" to ", " с ")),
                ClueFragment(help("what belongs to that day", "тем, что относится к этому дню"), listOf(3), 3),
                ClueFragment("."),
            )),
        ),
        translation = help("Reading for $formatted.", "Чтение на $formatted."),
    )
}
