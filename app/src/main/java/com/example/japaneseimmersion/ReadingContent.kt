package com.example.japaneseimmersion

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.roundToInt

// A null sentence index refers to the date heading.
internal data class ReadingPosition(val sentence: Int?, val part: Int)

internal sealed interface ReadingHelp {
    val position: ReadingPosition

    data class Word(override val position: ReadingPosition) : ReadingHelp

    data class Choose(override val position: ReadingPosition, val partners: List<Int>) : ReadingHelp

    data class Relationship(override val position: ReadingPosition, val connections: List<Connection>) : ReadingHelp

    data class Translation(override val position: ReadingPosition, val revealed: Boolean = false) : ReadingHelp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingScreen(
    edition: Edition?,
    date: LocalDate,
    language: HelpLanguage,
    failed: Boolean,
    onRetry: () -> Unit,
    scroll: ScrollState,
    help: ReadingHelp?,
    onHelp: (ReadingHelp?) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val heading = remember(date, language, edition != null, failed) {
        if (edition == null && !failed) ReadingStatusText.LOADING.passage(language)
        else readingHeading(date, language)
    }
    val passages = remember(edition, failed, language) {
        edition?.sentences ?: if (failed) listOf(
            ReadingStatusText.UNAVAILABLE.passage(language),
            ReadingStatusText.RETRY.passage(language),
        ) else emptyList()
    }
    fun passageAt(position: ReadingPosition): Sentence = position.sentence?.let(passages::get) ?: heading
    val tapWord: (ReadingPosition) -> Unit = { position ->
        val pending = help as? ReadingHelp.Choose
        if (pending != null && pending.position.sentence == position.sentence && position.part in pending.partners) {
            val matching = passageAt(position).connections.filter {
                pending.position.part in it.entries && position.part in it.entries
            }
            onHelp(ReadingHelp.Relationship(pending.position, matching))
        } else {
            onHelp(ReadingHelp.Word(position))
        }
    }
    val longPress: (ReadingPosition) -> Unit = { onHelp(ReadingHelp.Translation(it)) }
    val dismiss = { onHelp(null) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
    )
    val latestHelp by rememberUpdatedState(help)
    val onDismiss by rememberUpdatedState(dismiss)
    // Keep the last clue composed until the sheet has finished sliding out.
    var previousHelp by remember { mutableStateOf<ReadingHelp?>(null) }
    if (help != null) SideEffect { previousHelp = help }
    val visibleHelp = help ?: previousHelp
    val clue = visibleHelp?.let { describeClue(passageAt(it.position), it, tapWord, onHelp) }
    val highlights = if (help == null) emptyMap() else checkNotNull(clue).highlights
    LaunchedEffect(sheet, help != null) {
        snapshotFlow { sheet.hasPartiallyExpandedState }.first { it }
        if (help != null) {
            if (sheet.currentValue == SheetValue.Expanded) sheet.expand() else sheet.partialExpand()
        } else if (previousHelp != null || sheet.currentValue != SheetValue.Hidden) {
            sheet.hide()
            previousHelp = null
        }
    }
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.currentValue }.drop(1).collect { value ->
            if (value == SheetValue.Hidden && latestHelp != null) onDismiss()
        }
    }

    val onBlankTap = dismiss.takeIf { help != null }
    val headingModifier = if (edition == null && !failed && help == null) {
        val pulse = rememberInfiniteTransition(label = "reading load").animateFloat(
            initialValue = 1f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
            label = "title opacity",
        )
        Modifier.graphicsLayer { alpha = pulse.value }
    } else Modifier
    ImmersionScreen(
        title = R.string.daily_reading,
        onBack = onBack,
        actions = actions,
        titleContent = {
            Passage(
                sentence = heading,
                highlights = if (help != null && help.position.sentence == null) highlights else emptyMap(),
                onWord = { tapWord(ReadingPosition(null, it)) },
                onSentence = { longPress(ReadingPosition(null, it)) },
                onBlankTap = onBlankTap,
                style = MaterialTheme.typography.titleLarge.copy(localeList = LocaleList("ja-JP")),
                maxLines = 2,
                modifier = headingModifier,
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val peekHeight = maxOf(maxHeight * 0.40f, minOf(152.dp, maxHeight * 0.55f))
            val contentHeight = (maxHeight * 0.68f - 48.dp).coerceAtLeast(0.dp)
            BottomSheetScaffold(
                scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheet),
                sheetPeekHeight = peekHeight,
                sheetMaxWidth = dimensionResource(R.dimen.reader_max_width),
                sheetContainerColor = if (visibleHelp == null) Color.Transparent
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                sheetContentColor = MaterialTheme.colorScheme.onSurface,
                sheetDragHandle = if (visibleHelp == null) null else { { BottomSheetDefaults.DragHandle() } },
                sheetContent = {
                    Box(Modifier.fillMaxWidth().height(contentHeight)) {
                        if (visibleHelp != null && clue != null) ClueContent(clue, visibleHelp, language)
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                val blankTap by rememberUpdatedState(onBlankTap)
                Box(Modifier.fillMaxSize().pointerInput(help != null) {
                    if (blankTap != null) detectTapGestures(onTap = { blankTap?.invoke() })
                }) {
                    val body = Modifier.fillMaxWidth().layout { measurable, constraints ->
                        // The standard sheet overlays its body. Clip at the live sheet edge.
                        val top = if (visibleHelp == null) constraints.maxHeight else {
                            runCatching { sheet.requireOffset().roundToInt() }
                                .getOrDefault(constraints.maxHeight).coerceIn(0, constraints.maxHeight)
                        }
                        val reader = measurable.measure(constraints.copy(minHeight = top, maxHeight = top))
                        layout(reader.width, reader.height) { reader.placeRelative(0, 0) }
                    }
                    if (edition != null) {
                        Article(
                            edition, scroll, help?.position, highlights, sheet.currentValue,
                            tapWord, longPress, onBlankTap, body,
                        )
                    } else {
                        ReadingStatus(failed, onRetry, onRetryClue = { tapWord(ReadingPosition(1, 0)) }, modifier = body) {
                            Passage(
                                sentence = passages[0],
                                highlights = if (help?.position?.sentence == 0) highlights else emptyMap(),
                                onWord = { tapWord(ReadingPosition(0, it)) },
                                onSentence = { longPress(ReadingPosition(0, it)) },
                                onBlankTap = onBlankTap,
                                style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Article(
    edition: Edition,
    scroll: ScrollState,
    selection: ReadingPosition?,
    highlights: Map<Int, SpanStyle>,
    sheetPosition: SheetValue,
    onWord: (ReadingPosition) -> Unit,
    onSentence: (ReadingPosition) -> Unit,
    onBlankTap: (() -> Unit)?,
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
                    sheetPosition = sheetPosition,
                    onWord = { onWord(ReadingPosition(index, it)) },
                    onSentence = { onSentence(ReadingPosition(index, it)) },
                    onBlankTap = onBlankTap,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 21.sp, lineHeight = 32.sp, localeList = LocaleList("ja-JP"),
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Passage(
    sentence: Sentence,
    highlights: Map<Int, SpanStyle>,
    onWord: (Int) -> Unit,
    onSentence: (Int) -> Unit,
    onBlankTap: (() -> Unit)?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    anchor: Int? = null,
    sheetPosition: SheetValue? = null,
    maxLines: Int = Int.MAX_VALUE,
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
    val blankTap by rememberUpdatedState(onBlankTap)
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
    LaunchedEffect(bounds, anchor, sheetPosition) {
        if (bounds != null) requester.bringIntoView(bounds)
    }
    Text(
        text = text,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.fillMaxWidth().bringIntoViewRequester(requester)
            .pointerInput(sentence) {
                fun partAt(position: Offset): Int? {
                    val offset = layout?.characterAt(position) ?: return null
                    return sentence.parts.indices.firstOrNull { offset in offsets[it] until offsets[it + 1] }
                }
                detectTapGestures(
                    onTap = { position ->
                        val part = partAt(position)
                        if (part == null) blankTap?.invoke()
                        else if (sentence.parts[part].lookup != null) tap(part)
                    },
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
