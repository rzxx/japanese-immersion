package com.example.japaneseimmersion

import android.content.Context
import android.util.TypedValue
import android.view.animation.AnimationSet
import android.view.animation.AnimationUtils
import android.view.animation.TranslateAnimation
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.res.use
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import java.time.LocalDate

internal enum class DailyDestination { READING, ARCHIVE, PAST_READING, KANJI }

@Composable
internal fun DailyNavigation(
    destinations: List<DailyDestination>,
    today: LocalDate,
    pastDate: LocalDate?,
    language: HelpLanguage,
    library: ReadingLibrary?,
    past: Edition?,
    failed: Boolean,
    pastFailed: Boolean,
    help: ReadingHelp?,
    onHelp: (ReadingHelp?) -> Unit,
    onRetry: () -> Unit,
    onRetryPast: () -> Unit,
    onKanji: () -> Unit,
    onArchive: () -> Unit,
    onDate: (LocalDate) -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    // A retained navigation entry reads the latest edition and help while staying on the same screen.
    val currentLibrary by rememberUpdatedState(library)
    val currentPast by rememberUpdatedState(past)
    val currentHelp by rememberUpdatedState(help)
    val loadFailed by rememberUpdatedState(failed)
    val pastLoadFailed by rememberUpdatedState(pastFailed)
    val currentDay by rememberUpdatedState(today)
    val selectedDay by rememberUpdatedState(pastDate)
    val clueLanguage by rememberUpdatedState(language)
    val edition = library?.edition
    val articleScroll by rememberUpdatedState(key(edition?.date, edition?.revision) { rememberScrollState() })
    val pastScroll by rememberUpdatedState(key(past?.date, past?.revision) { rememberScrollState() })
    val archiveScroll = rememberLazyListState()
    val context = LocalContext.current
    val openMotion = remember(context) {
        context.activityMotion(android.R.attr.activityOpenEnterAnimation, android.R.attr.activityOpenExitAnimation)
    }
    val closeMotion = remember(context) {
        context.activityMotion(android.R.attr.activityCloseEnterAnimation, android.R.attr.activityCloseExitAnimation)
    }
    NavDisplay(
        backStack = destinations,
        modifier = Modifier.fillMaxSize(),
        onBack = onBack,
        transitionSpec = { readerFade(openMotion) },
        popTransitionSpec = { readerFade(closeMotion) },
        entryProvider = { destination ->
            NavEntry(destination) {
                when (destination) {
                    DailyDestination.READING, DailyDestination.PAST_READING -> {
                        val isPast = destination == DailyDestination.PAST_READING
                        val back = onBack.takeIf { isPast }
                        val reading = if (isPast) currentPast else currentLibrary?.edition
                        val failedReading = if (isPast) pastLoadFailed else loadFailed
                        val retry = if (isPast) onRetryPast else onRetry
                        val date = if (isPast) selectedDay ?: currentDay else currentDay
                        val actions: @Composable RowScope.() -> Unit = {
                            if (!isPast) TextButton(onClick = onArchive, enabled = !currentLibrary?.dates.isNullOrEmpty()) {
                                Text(stringResource(R.string.archive_action))
                            }
                            TextButton(onClick = onKanji, enabled = reading != null) {
                                Text(stringResource(R.string.kanji_action))
                            }
                            if (!isPast) {
                                IconButton(onClick = onSettings) {
                                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                                }
                            }
                        }
                        if (reading == null) {
                            key(date, failedReading, clueLanguage) {
                                var statusHelp by remember { mutableStateOf<ReadingHelp?>(null) }
                                ReadingScreen(
                                    edition = null,
                                    date = date,
                                    language = clueLanguage,
                                    failed = failedReading,
                                    onRetry = retry,
                                    scroll = if (isPast) pastScroll else articleScroll,
                                    help = statusHelp,
                                    onHelp = { statusHelp = it },
                                    actions = actions,
                                    onBack = back,
                                )
                            }
                        } else {
                            key(reading.date, reading.revision, reading.language) {
                                ReadingScreen(
                                    edition = reading,
                                    date = reading.date,
                                    language = reading.language,
                                    failed = false,
                                    onRetry = retry,
                                    scroll = if (isPast) pastScroll else articleScroll,
                                    help = currentHelp,
                                    onHelp = onHelp,
                                    actions = actions,
                                    onBack = back,
                                )
                            }
                        }
                    }
                    DailyDestination.ARCHIVE -> ImmersionScreen(title = R.string.archive_title, onBack = onBack) {
                        val dates = currentLibrary?.dates
                        if (dates == null) EditionStatus(loadFailed, onRetry)
                        else ArchiveContent(dates, archiveScroll, onDate)
                    }
                    DailyDestination.KANJI -> ImmersionScreen(title = R.string.daily_kanji, onBack = onBack) {
                        val isPast = DailyDestination.PAST_READING in destinations
                        val reading = if (isPast) currentPast else currentLibrary?.edition
                        if (reading == null) EditionStatus(if (isPast) pastLoadFailed else loadFailed, onRetry)
                        else KanjiContent(reading.kanji, reading.language)
                    }
                }
            }
        },
    )
}

private fun readerFade(motion: ActivityMotion): ContentTransform {
    val fade = tween<Float>(motion.durationMillis, easing = motion.easing)
    return fadeIn(fade) togetherWith fadeOut(fade)
}

private data class ActivityMotion(val durationMillis: Int, val easing: Easing)

// Settings uses the same Activity theme and inherits its window animations from Android.
private fun Context.activityMotion(enter: Int, exit: Int): ActivityMotion {
    val fallback = ActivityMotion(300, FastOutSlowInEasing)
    val style = TypedValue()
    if (!theme.resolveAttribute(android.R.attr.windowAnimationStyle, style, true) || style.resourceId == 0) {
        return fallback
    }
    val animations = obtainStyledAttributes(style.resourceId, intArrayOf(enter, exit)).use { attributes ->
        (0 until attributes.length()).mapNotNull { index ->
            val id = attributes.getResourceId(index, 0)
            if (id == 0) null else runCatching { AnimationUtils.loadAnimation(this, id) }.getOrNull()
        }
    }
    val duration = animations.maxOfOrNull { it.computeDurationHint() }?.toInt()?.takeIf { it > 0 }
        ?: return fallback
    val translation = animations.asSequence()
        .flatMap { if (it is AnimationSet) it.animations.asSequence() else sequenceOf(it) }
        .filterIsInstance<TranslateAnimation>()
        .firstOrNull()
    val easing = translation?.interpolator?.let { Easing(it::getInterpolation) } ?: fallback.easing
    return ActivityMotion(duration, easing)
}

@Composable
private fun ArchiveContent(
    dates: List<LocalDate>,
    scroll: LazyListState,
    onDate: (LocalDate) -> Unit,
) {
    LazyColumn(
        state = scroll,
        modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(dates, key = { it.toString() }) { date ->
            ListItem(modifier = Modifier.clickable { onDate(date) }) {
                Text(stringResource(R.string.archive_date, date.year, date.monthValue, date.dayOfMonth))
            }
        }
    }
}

@Composable
private fun EditionStatus(failed: Boolean, onRetry: () -> Unit) {
    Column(Modifier.padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (failed) {
            Text(stringResource(R.string.reading_error))
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        } else {
            CircularProgressIndicator()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImmersionScreen(
    title: Int,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    titleContent: @Composable () -> Unit = { Text(stringResource(title)) },
    content: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = titleContent,
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { insets ->
        Box(
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentAlignment = Alignment.TopCenter,
        ) {
            content()
        }
    }
}

@Composable
internal fun ImmersionTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    val paper = colorResource(R.color.paper)
    val ink = colorResource(R.color.ink)
    val muted = colorResource(R.color.muted_ink)
    val accent = colorResource(R.color.accent)
    val tinted = colorResource(R.color.clue_surface)
    val strongerSurface = lerp(tinted, ink, if (dark) 0.10f else 0.06f)
    val buttonSurface = lerp(tinted, muted, if (dark) 0.19f else 0.12f)
    MaterialTheme(
        colorScheme = scheme.copy(
            primary = accent,
            onPrimary = paper,
            primaryContainer = colorResource(R.color.selection),
            onPrimaryContainer = ink,
            secondary = muted,
            onSecondary = paper,
            secondaryContainer = buttonSurface,
            onSecondaryContainer = ink,
            background = paper,
            onBackground = ink,
            surface = paper,
            onSurface = ink,
            surfaceVariant = strongerSurface,
            onSurfaceVariant = muted,
            surfaceTint = accent,
            surfaceContainerLowest = if (dark) lerp(paper, scheme.surfaceContainerLowest, 0.26f) else paper,
            surfaceContainerLow = lerp(paper, tinted, 0.35f),
            surfaceContainer = lerp(paper, tinted, 0.65f),
            surfaceContainerHigh = tinted,
            surfaceContainerHighest = strongerSurface,
            outline = muted,
            outlineVariant = colorResource(R.color.surface_border),
        ),
        content = content,
    )
}
