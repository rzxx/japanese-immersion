package com.example.japaneseimmersion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import java.time.LocalDate

internal enum class DailyDestination { READING, ARCHIVE, KANJI }

@Composable
internal fun DailyNavigation(
    destinations: List<DailyDestination>,
    date: LocalDate,
    dates: List<LocalDate>?,
    language: HelpLanguage,
    edition: Edition?,
    failed: Boolean,
    kanjiTitle: Int,
    help: ReadingHelp?,
    onHelp: (ReadingHelp?) -> Unit,
    translatedSentences: Set<Int>,
    onTranslatedSentences: (Set<Int>) -> Unit,
    onRetry: () -> Unit,
    onKanji: () -> Unit,
    onArchive: () -> Unit,
    onDate: (LocalDate) -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    // A retained navigation entry reads the latest edition and help while staying on the same screen.
    val currentEdition by rememberUpdatedState(edition)
    val archiveDates by rememberUpdatedState(dates)
    val currentHelp by rememberUpdatedState(help)
    val currentTranslations by rememberUpdatedState(translatedSentences)
    val updateTranslations by rememberUpdatedState(onTranslatedSentences)
    val loadFailed by rememberUpdatedState(failed)
    val selectedDay by rememberUpdatedState(date)
    val clueLanguage by rememberUpdatedState(language)
    val currentKanjiTitle by rememberUpdatedState(kanjiTitle)
    val articleScroll by rememberUpdatedState(key(date, edition?.revision) { rememberScrollState() })
    val archiveScroll = rememberLazyListState()
    NavDisplay(
        backStack = destinations,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        onBack = onBack,
        transitionSpec = { readerFadeThrough() },
        popTransitionSpec = { readerFadeThrough() },
        predictivePopTransitionSpec = {
            // The previous screen is already underneath during the gesture.
            EnterTransition.None togetherWith fadeOut(tween(SCREEN_FADE_MILLIS, easing = LinearEasing))
        },
        entryProvider = { destination ->
            NavEntry(destination) {
                when (destination) {
                    DailyDestination.READING -> {
                        val reading = currentEdition
                        val readingDate = selectedDay
                        val readingLanguage = reading?.language ?: clueLanguage
                        val readingFailed = reading == null && loadFailed
                        val actions: @Composable RowScope.() -> Unit = {
                            IconButton(onClick = onArchive, enabled = !archiveDates.isNullOrEmpty()) {
                                Icon(painterResource(R.drawable.ic_archive), stringResource(R.string.archive_title))
                            }
                            IconButton(onClick = onKanji, enabled = reading != null) {
                                Icon(painterResource(R.drawable.ic_kanji), stringResource(currentKanjiTitle))
                            }
                            IconButton(onClick = onSettings) {
                                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                            }
                        }
                        key(readingDate, reading?.revision, readingLanguage, readingFailed) {
                            var statusHelp by remember { mutableStateOf<ReadingHelp?>(null) }
                            ReadingScreen(
                                edition = reading,
                                date = readingDate,
                                language = readingLanguage,
                                failed = readingFailed,
                                onRetry = onRetry,
                                scroll = articleScroll,
                                help = if (reading == null) statusHelp else currentHelp,
                                onHelp = if (reading == null) { value -> statusHelp = value } else onHelp,
                                translatedSentences = currentTranslations,
                                onTranslatedSentences = { updateTranslations(it) },
                                active = destinations.lastOrNull() == DailyDestination.READING,
                                actions = actions,
                            )
                        }
                    }
                    DailyDestination.ARCHIVE -> ImmersionScreen(title = R.string.archive_title, onBack = onBack) {
                        val dates = archiveDates
                        if (dates == null) EditionStatus(loadFailed, onRetry)
                        else ArchiveContent(dates, selectedDay, archiveScroll, onDate)
                    }
                    DailyDestination.KANJI -> ImmersionScreen(title = currentKanjiTitle, onBack = onBack) {
                        val reading = currentEdition
                        if (reading == null) EditionStatus(loadFailed, onRetry)
                        else KanjiContent(reading.kanji, reading.language)
                    }
                }
            }
        },
    )
}

private const val SCREEN_FADE_MILLIS = 300
private const val FADE_OUT_MILLIS = 105

private fun readerFadeThrough(): ContentTransform {
    val enter = fadeIn(tween(
        durationMillis = SCREEN_FADE_MILLIS - FADE_OUT_MILLIS,
        delayMillis = FADE_OUT_MILLIS,
        easing = LinearOutSlowInEasing,
    ))
    val exit = fadeOut(tween(FADE_OUT_MILLIS, easing = LinearEasing))
    return enter togetherWith exit
}

@Composable
private fun ArchiveContent(
    dates: List<LocalDate>,
    selectedDate: LocalDate,
    scroll: LazyListState,
    onDate: (LocalDate) -> Unit,
) {
    val latestDate = dates.firstOrNull()
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        state = scroll,
        modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth()
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(dates, key = { it.toString() }) { date ->
            val isLatest = date == latestDate
            val isSelected = date == selectedDate
            ListItem(
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .selectable(selected = isSelected, role = Role.RadioButton) { onDate(date) },
                colors = ListItemDefaults.colors(
                    containerColor = if (isSelected) colors.primaryContainer else colors.surface,
                    headlineColor = if (isSelected) colors.primary else colors.onSurface,
                ),
                trailingContent = if (isLatest || isSelected) {
                    {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isSelected) {
                                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.primary)
                            }
                            if (isLatest) {
                                Text(
                                    stringResource(R.string.latest_edition),
                                    color = colors.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                } else null,
            ) {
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
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier = modifier,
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
