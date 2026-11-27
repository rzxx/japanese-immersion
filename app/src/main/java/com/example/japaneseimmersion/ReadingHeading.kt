package com.example.japaneseimmersion

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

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

private val englishDate = DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH)

internal fun readingHeading(date: LocalDate): Sentence = Sentence(
    parts = listOf(
        Part(
            "${date.monthValue}月",
            Lookup(japaneseMonths[date.monthValue - 1], date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)),
        ),
        Part("${date.dayOfMonth}日", Lookup(japaneseDays[date.dayOfMonth - 1], "Day ${date.dayOfMonth} of the month.")),
        Part("の", Lookup("", "Links a noun or phrase to a noun.")),
        Part("読みもの", Lookup("よみもの", "Something to read.")),
    ),
    connections = listOf(
        Connection(listOf(
            ClueFragment("This particle", listOf(2), 2), ClueFragment(" links "),
            ClueFragment("the date", listOf(0, 1), 1), ClueFragment(" to "),
            ClueFragment("what belongs to that day", listOf(3), 3), ClueFragment("."),
        )),
    ),
    translation = "Reading for ${date.format(englishDate)}.",
)
