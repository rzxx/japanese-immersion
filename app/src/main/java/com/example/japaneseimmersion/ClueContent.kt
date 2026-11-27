package com.example.japaneseimmersion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class Clue(
    val title: String,
    val highlights: Map<Int, SpanStyle>,
    val body: AnnotatedString? = null,
    val action: (() -> Unit)? = null,
    val actionLabel: Int? = null,
    val choices: List<ClueChoice> = emptyList(),
    val reading: String = "",
)

internal data class ClueChoice(val word: String, val color: Color, val select: () -> Unit)

@Composable
internal fun describeClue(
    sentence: Sentence,
    help: ReadingHelp,
    tapWord: (ReadingPosition) -> Unit,
    onHelp: (ReadingHelp?) -> Unit,
): Clue {
    val position = help.position
    val selected = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        textDecoration = TextDecoration.Underline,
    )
    val colors = listOf(
        colorResource(R.color.connection_gold), colorResource(R.color.connection_blue),
        colorResource(R.color.connection_purple), colorResource(R.color.connection_rose),
    )
    return when (help) {
        is ReadingHelp.Word -> {
            val part = sentence.parts[position.part]
            val lookup = checkNotNull(part.lookup)
            val connections = sentence.connections.filter { position.part in it.entries }
            val next = when (connections.size) {
                0 -> null
                1 -> ReadingHelp.Relationship(position, connections)
                else -> ReadingHelp.Choose(
                    position, connections.flatMap { it.entries }.distinct().filter { it != position.part }.sorted(),
                )
            }
            Clue(
                title = part.text,
                reading = lookup.reading,
                highlights = mapOf(position.part to selected),
                body = AnnotatedString(lookup.meaning),
                action = next?.let { { onHelp(it) } },
            )
        }
        is ReadingHelp.Choose -> {
            val partners = help.partners.mapIndexed { index, part -> part to colors[index % colors.size] }
            Clue(
                title = stringResource(R.string.connections),
                highlights = partners.associate { (part, color) -> part to SpanStyle(background = color) } +
                    (position.part to selected),
                choices = partners.map { (part, color) ->
                    ClueChoice(sentence.parts[part].text, color) { tapWord(position.copy(part = part)) }
                },
            )
        }
        is ReadingHelp.Relationship -> {
            val roles = mutableMapOf(position.part to selected)
            val highlights = mutableMapOf(position.part to selected)
            val body = buildAnnotatedString {
                help.connections.forEachIndexed { index, connection ->
                    if (index > 0) append("\n\n")
                    for (fragment in connection.clue) {
                        val entry = fragment.entry
                        if (entry == null) {
                            append(fragment.text)
                        } else {
                            val style = roles.getOrPut(entry) { SpanStyle(background = colors[(roles.size - 1) % colors.size]) }
                            fragment.parts.forEach { highlights[it] = SpanStyle(background = style.background) }
                            withStyle(style) { append(fragment.text) }
                        }
                    }
                }
            }
            Clue(stringResource(R.string.connections), highlights + (position.part to selected), body)
        }
        is ReadingHelp.Translation -> Clue(
            title = stringResource(when {
                help.revealed -> R.string.translation
                position.sentence == null -> R.string.this_title
                else -> R.string.sentence
            }),
            highlights = sentence.parts.indices.associateWith { SpanStyle(background = selected.background) },
            body = if (help.revealed) AnnotatedString(sentence.translation) else null,
            action = if (help.revealed) null else { { onHelp(help.copy(revealed = true)) } },
            actionLabel = R.string.reveal_translation,
        )
    }
}

@Composable
internal fun ClueContent(clue: Clue, help: ReadingHelp, language: HelpLanguage) {
    val japanese = LocaleList("ja-JP")
    key(help) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = dimensionResource(R.dimen.reader_margin)).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    if (clue.reading.isNotEmpty()) {
                        Text(
                            clue.reading,
                            style = MaterialTheme.typography.labelLarge.copy(localeList = japanese),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        clue.title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Medium, localeList = japanese,
                        ),
                    )
                }
                if (clue.action != null && clue.actionLabel == null) {
                    FilledTonalIconButton(onClick = clue.action) {
                        Icon(
                            painterResource(R.drawable.ic_connection),
                            contentDescription = stringResource(R.string.connections),
                        )
                    }
                }
            }
            if (clue.body != null && clue.body.isNotEmpty()) {
                Text(
                    clue.body,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(language.tag),
                    ),
                )
            }
            if (clue.choices.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in clue.choices) {
                        TextButton(
                            onClick = choice.select,
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = choice.color, contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) { Text(choice.word) }
                    }
                }
            }
            if (clue.action != null && clue.actionLabel != null) {
                TextButton(onClick = clue.action) { Text(stringResource(clue.actionLabel)) }
            }
        }
    }
}
