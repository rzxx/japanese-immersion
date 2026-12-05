package com.example.japaneseimmersion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val japanese = LocaleList("ja-JP")

@Composable
internal fun KanjiContent(kanji: Kanji, language: HelpLanguage) {
    val study = kanji.study
    val glossLocale = LocaleList(language.tag)
    val margin = dimensionResource(R.dimen.reader_margin)
    Column(
        modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(horizontal = margin, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    kanji.character,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 86.sp, lineHeight = 98.sp, localeList = japanese),
                )
                if (study != null) {
                    Text(
                        study.meaning,
                        style = MaterialTheme.typography.titleLarge.copy(localeList = glossLocale),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.kanji_strokes, study.strokes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (study != null) {
            if (study.kunReadings.isNotEmpty()) {
                ReadingGroup(
                    R.string.kanji_kun, study.kunReadings,
                    kanji.examples.filter { it.type == KanjiReading.KUN }, kanji.character, glossLocale,
                )
            }
            if (study.onReadings.isNotEmpty()) {
                ReadingGroup(
                    R.string.kanji_on, study.onReadings,
                    kanji.examples.filter { it.type == KanjiReading.ON }, kanji.character, glossLocale,
                )
            }
        }
        val otherExamples = if (study == null) kanji.examples else kanji.examples.filter { it.type == null }
        if (otherExamples.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.kanji_examples), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                for (example in otherExamples) ExampleWord(example, kanji.character, glossLocale)
            }
        }
    }
}

@Composable
private fun ReadingGroup(
    title: Int,
    readings: List<String>,
    examples: List<KanjiExample>,
    character: String,
    glossLocale: LocaleList,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                readings.joinToString("・"),
                style = MaterialTheme.typography.titleMedium.copy(localeList = japanese),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        for (example in examples) ExampleWord(example, character, glossLocale)
    }
}

@Composable
private fun ExampleWord(example: KanjiExample, character: String, glossLocale: LocaleList) {
    val emphasis = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    val word = buildAnnotatedString {
        append(example.word)
        var start = example.word.indexOf(character)
        while (start >= 0) {
            addStyle(emphasis, start, start + character.length)
            start = example.word.indexOf(character, start + character.length)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(word, style = MaterialTheme.typography.titleMedium.copy(localeList = japanese))
            Text(
                example.reading,
                style = MaterialTheme.typography.bodyMedium.copy(localeList = japanese),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(example.meaning, style = MaterialTheme.typography.bodyMedium.copy(localeList = glossLocale))
    }
}
