package com.example.japaneseimmersion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

// A null sentence index refers to the date heading.
internal data class ReadingPosition(val sentence: Int?, val part: Int)

internal sealed interface ReadingHelp {
    sealed interface Passage : ReadingHelp {
        val position: ReadingPosition
    }

    data class Word(override val position: ReadingPosition) : Passage

    data class Choose(override val position: ReadingPosition, val partners: List<Int>) : Passage

    data class Relationship(override val position: ReadingPosition, val connections: List<Connection>) : Passage

    data class Translate(override val position: ReadingPosition) : Passage

    data class Original(override val position: ReadingPosition) : Passage

    data class InterfaceTranslation(override val position: ReadingPosition, val revealed: Boolean = false) : Passage

    data object Completed : ReadingHelp
}

private class HoldIndicator {
    var coordinates: LayoutCoordinates? = null
    var press by mutableStateOf<HoldPress?>(null)

    fun atTouch(source: LayoutCoordinates?, position: Offset): HoldPress? {
        val screen = coordinates ?: return null
        if (source == null || !source.isAttached || !screen.isAttached) return null
        return HoldPress(screen.localPositionOf(source, position), source.size.width / 2f)
    }

    fun clear(press: HoldPress) {
        if (this.press === press) this.press = null
    }
}

private class HoldPress(val center: Offset, val maxRadius: Float) {
    val progress = Animatable(0f)
    val opacity = Animatable(1f)
    var completed by mutableStateOf(false)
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
    translatedSentences: Set<Int>,
    onTranslatedSentences: (Set<Int>) -> Unit,
    active: Boolean,
    actions: @Composable RowScope.() -> Unit,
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
    val longPress: (ReadingPosition) -> Unit = { position ->
        onHelp(if (edition != null && position.sentence != null) ReadingHelp.Translate(position)
            else ReadingHelp.InterfaceTranslation(position))
    }
    val pieceComplete = edition != null && translatedSentences.size == edition.sentences.size
    val currentHelp = help ?: ReadingHelp.Completed.takeIf { pieceComplete }
    val selection = (currentHelp as? ReadingHelp.Passage)?.position
    val dismiss = { onHelp(null) }
    var restoreBlocked by remember { mutableStateOf(false) }
    val replaceSentence: (Int, Boolean) -> Unit = { index, translate ->
        val updated = if (translate) translatedSentences + index else translatedSentences - index
        // The restore button takes the place of the last translation button.
        if (updated.size == edition?.sentences?.size) restoreBlocked = true
        onTranslatedSentences(updated)
        onHelp(null)
    }
    LaunchedEffect(restoreBlocked) {
        if (restoreBlocked) {
            delay(400L)
            restoreBlocked = false
        }
    }
    BackHandler(enabled = active && help != null, onBack = dismiss)
    val latestHelp by rememberUpdatedState(currentHelp)
    val keepPrompt by rememberUpdatedState(pieceComplete)
    val onDismiss by rememberUpdatedState(dismiss)
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
        confirmValueChange = { value ->
            if (value == SheetValue.Hidden && keepPrompt) {
                onDismiss()
                false
            } else true
        },
    )
    // Keep the last clue composed until the sheet has finished sliding out.
    var previousHelp by remember { mutableStateOf<ReadingHelp?>(null) }
    if (currentHelp != null) SideEffect { previousHelp = currentHelp }
    val visibleHelp = currentHelp ?: previousHelp
    val clue = when (visibleHelp) {
        is ReadingHelp.Passage -> describeClue(passageAt(visibleHelp.position), visibleHelp, tapWord, onHelp, replaceSentence)
        ReadingHelp.Completed -> describeCompletionClue(restoreEnabled = pieceComplete && !restoreBlocked) {
            onTranslatedSentences(emptySet())
            onHelp(null)
        }
        null -> null
    }
    val highlights = if (currentHelp == null) emptyMap() else checkNotNull(clue).highlights
    LaunchedEffect(sheet, currentHelp != null, pieceComplete) {
        snapshotFlow { sheet.hasPartiallyExpandedState }.first { it }
        if (currentHelp != null) {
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
    val headingModifier = if (edition == null && !failed && currentHelp == null) {
        val pulse = rememberInfiniteTransition(label = "reading load").animateFloat(
            initialValue = 1f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
            label = "title opacity",
        )
        Modifier.graphicsLayer { alpha = pulse.value }
    } else Modifier
    val holdIndicator = remember { HoldIndicator() }
    val completedHold = holdIndicator.press?.takeIf { it.completed }
    LaunchedEffect(completedHold) {
        if (completedHold != null) {
            delay(120L)
            completedHold.opacity.animateTo(0f, tween(240))
            holdIndicator.clear(completedHold)
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    ImmersionScreen(
        title = R.string.daily_reading,
        actions = actions,
        // The cue can extend across the scroll viewport and the title bar.
        modifier = Modifier.onGloballyPositioned { holdIndicator.coordinates = it }.drawWithContent {
            drawContent()
            val press = holdIndicator.press ?: return@drawWithContent
            val opacity = press.opacity.value
            val progress = if (press.completed) 1f else press.progress.value
            val radius = minOf(72.dp.toPx(), press.maxRadius)
            drawCircle(accent.copy(alpha = 0.18f * opacity), radius, center = press.center)
            drawCircle(accent.copy(alpha = 0.31f * opacity), radius * progress, center = press.center)
        },
        titleContent = {
            Passage(
                sentence = heading,
                holdIndicator = holdIndicator,
                highlights = if (selection != null && selection.sentence == null) highlights else emptyMap(),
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
                Box(Modifier.fillMaxSize().pointerInput(onBlankTap != null) {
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
                            edition, scroll, selection, highlights, sheet.currentValue,
                            translatedSentences, holdIndicator, tapWord, longPress,
                            onTranslatedTap = if (pieceComplete) null else { index ->
                                onHelp(ReadingHelp.Original(ReadingPosition(index, 0)))
                            },
                            onBlankTap = onBlankTap, modifier = body,
                        )
                    } else {
                        ReadingStatus(failed, onRetry, onRetryClue = { tapWord(ReadingPosition(1, 0)) }, modifier = body) {
                            Passage(
                                sentence = passages[0],
                                holdIndicator = holdIndicator,
                                highlights = if (selection?.sentence == 0) highlights else emptyMap(),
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
    translatedSentences: Set<Int>,
    holdIndicator: HoldIndicator,
    onWord: (ReadingPosition) -> Unit,
    onSentence: (ReadingPosition) -> Unit,
    onTranslatedTap: ((Int) -> Unit)?,
    onBlankTap: (() -> Unit)?,
    modifier: Modifier,
) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 21.sp, lineHeight = 32.sp)
    val slideDistance = with(LocalDensity.current) { 14.dp.roundToPx() }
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
                val translated = index in translatedSentences
                AnimatedContent(
                    targetState = translated,
                    modifier = Modifier.fillMaxWidth(),
                    transitionSpec = {
                        val enter = fadeIn(tween(220, delayMillis = 45)) +
                            slideInHorizontally(tween(265)) { if (targetState) -slideDistance else slideDistance }
                        (enter togetherWith fadeOut(tween(120))).using(SizeTransform { _, _ -> tween(265) })
                    },
                    label = "sentence language",
                ) { showTranslation ->
                    val interactive = translated == showTranslation
                    if (showTranslation) {
                        TranslatedPassage(
                            text = sentence.translation,
                            style = style.copy(localeList = LocaleList(edition.language.tag)),
                            selected = interactive && active != null,
                            interactive = interactive,
                            sheetPosition = sheetPosition,
                            onTap = onTranslatedTap?.let { { it(index) } },
                        )
                    } else {
                        Passage(
                            sentence = sentence,
                            holdIndicator = holdIndicator,
                            anchor = active?.part.takeIf { interactive },
                            highlights = if (interactive && active != null) highlights else emptyMap(),
                            sheetPosition = sheetPosition,
                            onWord = { onWord(ReadingPosition(index, it)) },
                            onSentence = { onSentence(ReadingPosition(index, it)) },
                            onBlankTap = onBlankTap,
                            style = style.copy(localeList = LocaleList("ja-JP")),
                            modifier = if (interactive) Modifier else Modifier.clearAndSetSemantics { },
                            interactive = interactive,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranslatedPassage(
    text: String,
    style: TextStyle,
    selected: Boolean,
    interactive: Boolean,
    sheetPosition: SheetValue,
    onTap: (() -> Unit)?,
) {
    val requester = remember { BringIntoViewRequester() }
    var firstLine by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(selected, firstLine, sheetPosition) {
        if (selected) firstLine?.let { requester.bringIntoView(it) }
    }
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Unspecified
    val action = when {
        !interactive -> Modifier.clearAndSetSemantics { }
        onTap != null -> Modifier.clickable(onClickLabel = stringResource(R.string.restore_sentence), onClick = onTap)
        else -> Modifier
    }
    Text(
        text = AnnotatedString(text, SpanStyle(background = background)),
        style = style,
        color = MaterialTheme.colorScheme.primary,
        onTextLayout = { firstLine = Rect(0f, 0f, it.size.width.toFloat(), it.getLineBottom(0)) },
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(requester).then(action),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Passage(
    sentence: Sentence,
    holdIndicator: HoldIndicator,
    highlights: Map<Int, SpanStyle>,
    onWord: (Int) -> Unit,
    onSentence: (Int) -> Unit,
    onBlankTap: (() -> Unit)?,
    style: TextStyle,
    modifier: Modifier = Modifier,
    anchor: Int? = null,
    sheetPosition: SheetValue? = null,
    maxLines: Int = Int.MAX_VALUE,
    interactive: Boolean = true,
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
    val translationLabel = stringResource(R.string.reveal_translation)
    val haptics = LocalHapticFeedback.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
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
    val interaction = if (interactive) {
        Modifier.pointerInput(sentence) {
            fun partAt(position: Offset): Int? {
                val offset = layout?.characterAt(position) ?: return null
                return sentence.parts.indices.firstOrNull { offset in offsets[it] until offsets[it + 1] }
            }
            val timeout = viewConfiguration.longPressTimeoutMillis
            val indicatorDelay = (timeout / 3).coerceAtMost(150L)
            var pendingPress: HoldPress? = null
            detectTapGestures(
                onPress = { position ->
                    val press = if (partAt(position) != null) holdIndicator.atTouch(coordinates, position) else null
                    if (press != null) coroutineScope {
                        pendingPress = press
                        val indicator = launch {
                            delay(indicatorDelay)
                            holdIndicator.press = press
                            press.progress.animateTo(1f, tween((timeout - indicatorDelay).toInt(), easing = LinearEasing))
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            indicator.cancel()
                            if (pendingPress === press) pendingPress = null
                            if (!press.completed) holdIndicator.clear(press)
                        }
                    }
                },
                onTap = { position ->
                    val part = partAt(position)
                    if (part == null) blankTap?.invoke()
                    else if (sentence.parts[part].lookup != null) tap(part)
                },
                onLongPress = { position ->
                    partAt(position)?.let { part ->
                        pendingPress?.completed = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        hold(part)
                    }
                },
            )
        }.semantics {
            customActions = actions
            onLongClick(label = translationLabel) { hold(0); true }
        }
    } else Modifier
    Text(
        text = text,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.fillMaxWidth().bringIntoViewRequester(requester).then(interaction)
            .onGloballyPositioned { coordinates = it },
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
