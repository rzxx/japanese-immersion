package com.example.japaneseimmersion

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal data class ReadingPosition(val sentence: Int, val part: Int)

internal sealed interface ReadingHelp {
    val position: ReadingPosition

    data class Word(override val position: ReadingPosition) : ReadingHelp

    data class Choose(override val position: ReadingPosition, val partners: List<Int>) : ReadingHelp

    data class Relationship(override val position: ReadingPosition, val connections: List<Connection>) : ReadingHelp

    data class Translation(override val position: ReadingPosition, val revealed: Boolean = false) : ReadingHelp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingContent(
    edition: Edition,
    scroll: ScrollState,
    help: ReadingHelp?,
    onHelp: (ReadingHelp?) -> Unit,
) {
    val tapWord: (ReadingPosition) -> Unit = { position ->
        val pending = help as? ReadingHelp.Choose
        if (pending != null && pending.position.sentence == position.sentence && position.part in pending.partners) {
            val matching = edition.sentences[position.sentence].connections.filter {
                pending.position.part in it.entries && position.part in it.entries
            }
            onHelp(ReadingHelp.Relationship(pending.position, matching))
        } else {
            onHelp(ReadingHelp.Word(position))
        }
    }
    val longPress: (ReadingPosition) -> Unit = { onHelp(ReadingHelp.Translation(it)) }
    val width = dimensionResource(R.dimen.reader_max_width)
    if (help == null) {
        Article(edition, scroll, null, emptyMap(), false, tapWord, longPress, Modifier.fillMaxSize())
        return
    }

    val sentence = edition.sentences[help.position.sentence]
    val clue = describeClue(sentence, help, tapWord, onHelp)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val peekHeight = maxOf(maxHeight * 0.40f, minOf(136.dp, maxHeight * 0.55f))
        val sheetHeight = maxHeight * 0.68f
        val sheet = rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded),
        )
        BottomSheetScaffold(
            scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheet),
            sheetPeekHeight = peekHeight,
            sheetMaxWidth = width,
            sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            sheetContentColor = MaterialTheme.colorScheme.onSurface,
            sheetShadowElevation = 0.dp,
            sheetDragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) },
            sheetContent = {
                ClueContent(
                    clue, help, onClose = { onHelp(null) },
                    modifier = Modifier.height((sheetHeight - 48.dp).coerceAtLeast(0.dp)),
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Article(
                edition, scroll, help.position, clue.highlights, sheet.currentValue == SheetValue.Expanded,
                tapWord, longPress,
                Modifier.fillMaxWidth().layout { measurable, constraints ->
                    // The standard sheet overlays its body. Clip the article viewport at the sheet's live top edge.
                    val fallback = constraints.maxHeight - peekHeight.roundToPx()
                    val top = runCatching { sheet.requireOffset().roundToInt() }.getOrDefault(fallback)
                        .coerceIn(0, constraints.maxHeight)
                    val reader = measurable.measure(constraints.copy(minHeight = top, maxHeight = top))
                    layout(reader.width, reader.height) { reader.placeRelative(0, 0) }
                },
            )
        }
    }
}

@Composable
private fun Article(
    edition: Edition,
    scroll: ScrollState,
    selection: ReadingPosition?,
    highlights: Map<Int, SpanStyle>,
    sheetExpanded: Boolean,
    onWord: (ReadingPosition) -> Unit,
    onSentence: (ReadingPosition) -> Unit,
    modifier: Modifier,
) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth()
                .verticalScroll(scroll).padding(
                    start = dimensionResource(R.dimen.reader_margin),
                    end = dimensionResource(R.dimen.reader_margin),
                    top = dimensionResource(R.dimen.reader_start),
                    bottom = 32.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            edition.sentences.forEachIndexed { index, sentence ->
                val active = selection?.takeIf { it.sentence == index }
                Passage(
                    sentence = sentence,
                    anchor = active?.part,
                    highlights = if (active == null) emptyMap() else highlights,
                    sheetExpanded = sheetExpanded,
                    onWord = { onWord(ReadingPosition(index, it)) },
                    onSentence = { onSentence(ReadingPosition(index, it)) },
                )
            }
        }
    }
}

@Composable
private fun Passage(
    sentence: Sentence,
    anchor: Int?,
    highlights: Map<Int, SpanStyle>,
    sheetExpanded: Boolean,
    onWord: (Int) -> Unit,
    onSentence: (Int) -> Unit,
) {
    val offsets = remember(sentence) {
        sentence.parts.runningFold(0) { offset, part -> offset + part.text.length }
    }
    val text = remember(sentence, highlights) {
        buildAnnotatedString {
            sentence.parts.forEachIndexed { index, part ->
                val style = highlights[index]
                if (style == null) append(part.text)
                else withStyle(style) { append(part.text) }
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val requester = remember { BringIntoViewRequester() }
    val tap by rememberUpdatedState(onWord)
    val hold by rememberUpdatedState(onSentence)
    val translationLabel = stringResource(R.string.translation)
    // The Android Compose accessibility bridge has 32 custom action IDs per node.
    val actions = sentence.parts.mapIndexedNotNull { index, part ->
        if (part.lookup == null) null
        else CustomAccessibilityAction(stringResource(R.string.lookup_word, part.text)) { tap(index); true }
    }.take(32)
    val layoutForAnchor = layout?.takeIf { anchor != null }
    val bounds = layoutForAnchor?.let { result ->
        val line = result.getLineForOffset(offsets[checkNotNull(anchor)])
        Rect(0f, result.getLineTop(line), result.size.width.toFloat(), result.getLineBottom(line))
    }
    LaunchedEffect(bounds, anchor, sheetExpanded) {
        if (bounds != null) requester.bringIntoView(bounds)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 21.sp, lineHeight = 32.sp, localeList = LocaleList("ja-JP"),
        ),
        onTextLayout = { layout = it },
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(requester)
            .pointerInput(sentence) {
                fun partAt(position: Offset): Int? {
                    val offset = layout?.characterAt(position) ?: return null
                    return sentence.parts.indices.firstOrNull { offset in offsets[it] until offsets[it + 1] }
                }
                detectTapGestures(
                    onTap = { position -> partAt(position)?.let { if (sentence.parts[it].lookup != null) tap(it) } },
                    onLongPress = { position -> partAt(position)?.let(hold) },
                )
            }
            .semantics {
                customActions = actions
                onLongClick(label = translationLabel) { hold(0); true }
            },
    )
}

private fun TextLayoutResult.characterAt(position: Offset): Int? {
    if (position.y < 0 || position.y >= size.height) return null
    val line = getLineForVerticalPosition(position.y)
    if (position.x < getLineLeft(line) || position.x >= getLineRight(line)) return null
    val caret = getOffsetForPosition(position)
    val start = getLineStart(line)
    val end = getLineEnd(line, visibleEnd = true)
    if (end <= start) return null
    // Hit testing returns the nearest caret, which can be on the far side of the tapped character.
    val text = layoutInput.text.text
    return if (caret >= end || (caret > start && position.x < getHorizontalPosition(caret, usePrimaryDirection = true))) {
        Character.offsetByCodePoints(text, minOf(caret, end), -1)
    } else {
        caret
    }
}
