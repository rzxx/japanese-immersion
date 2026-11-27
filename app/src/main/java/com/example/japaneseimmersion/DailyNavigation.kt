package com.example.japaneseimmersion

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay

internal enum class DailyDestination { READING, KANJI }

@Composable
internal fun DailyNavigation(
    destinations: List<DailyDestination>,
    edition: Edition?,
    failed: Boolean,
    help: ReadingHelp?,
    onHelp: (ReadingHelp?) -> Unit,
    onRetry: () -> Unit,
    onKanji: () -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    // A retained navigation entry reads the latest edition and help while staying on the same screen.
    val currentEdition by rememberUpdatedState(edition)
    val currentHelp by rememberUpdatedState(help)
    val loadFailed by rememberUpdatedState(failed)
    val articleScroll by rememberUpdatedState(key(edition?.date, edition?.revision) { rememberScrollState() })
    NavDisplay(
        backStack = destinations,
        modifier = Modifier.fillMaxSize(),
        onBack = onBack,
        entryProvider = { destination ->
            NavEntry(destination) {
                when (destination) {
                    DailyDestination.READING -> {
                        val actions: @Composable RowScope.() -> Unit = {
                            TextButton(onClick = onKanji) { Text(stringResource(R.string.kanji_action)) }
                            IconButton(onClick = onSettings) {
                                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                            }
                        }
                        val reading = currentEdition
                        if (reading == null) {
                            ImmersionScreen(title = R.string.daily_reading, actions = actions) {
                                EditionStatus(loadFailed, onRetry)
                            }
                        } else {
                            key(reading.date, reading.revision) {
                                ReadingScreen(reading, articleScroll, currentHelp, onHelp, actions)
                            }
                        }
                    }
                    DailyDestination.KANJI -> ImmersionScreen(title = R.string.daily_kanji, onBack = onBack) {
                        val kanji = currentEdition?.kanji
                        if (kanji == null) EditionStatus(loadFailed, onRetry)
                        else KanjiContent(kanji)
                    }
                }
            }
        },
    )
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
private fun KanjiContent(kanji: Kanji) {
    val japanese = LocaleList("ja-JP")
    Column(
        modifier = Modifier.widthIn(max = dimensionResource(R.dimen.reader_max_width)).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(dimensionResource(R.dimen.reader_margin)),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            kanji.character, modifier = Modifier.fillMaxWidth(), fontSize = 98.sp, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.displayLarge.copy(localeList = japanese),
        )
        for (example in kanji.examples) {
            Column {
                Text(
                    stringResource(R.string.kanji_example, example.word, example.reading),
                    style = MaterialTheme.typography.headlineSmall.copy(localeList = japanese),
                )
                Text(example.meaning, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
