package com.example.japaneseimmersion

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

internal enum class ReadingStatusText {
    LOADING, UNAVAILABLE, RETRY;

    fun passage(language: HelpLanguage): Sentence {
        fun help(en: String, ru: String) = if (language == HelpLanguage.RUSSIAN) ru else en
        fun part(text: String, reading: String, en: String, ru: String) = Part(text, Lookup(reading, help(en, ru)))
        fun role(index: Int, en: String, ru: String) = ClueFragment(help(en, ru), listOf(index), index)
        return when (this) {
            LOADING -> Sentence(
                parts = listOf(
                    part("読み込み", "よみこみ", "Loading data.", "Загрузка данных."),
                    part("中", "ちゅう", "In progress, after an activity.", "В процессе, после названия действия."),
                    Part("…", null),
                ),
                connections = listOf(Connection(listOf(
                    role(1, "This suffix", "Этот суффикс"),
                    ClueFragment(help(" shows that ", " показывает, что ")),
                    role(0, "this activity", "это действие"),
                    ClueFragment(help(" is in progress.", " ещё продолжается.")),
                ))),
                translation = help("Loading…", "Загрузка…"),
            )
            UNAVAILABLE -> Sentence(
                parts = listOf(
                    part("読みもの", "よみもの", "Something to read.", "Текст для чтения."),
                    part("を", "", "Marks the object of an action.", "Частица прямого дополнения."),
                    part("開けませんでした", "あけませんでした",
                        "To open · polite negative past form.", "Открыть · вежливая отрицательная форма прошедшего времени."),
                    Part("。", null),
                ),
                connections = listOf(Connection(listOf(
                    role(1, "This particle", "Эта частица"),
                    ClueFragment(help(" marks ", " отмечает ")),
                    role(0, "what", "то, на что"),
                    ClueFragment(help(" the ", " направлено ")),
                    role(2, "action", "действие"),
                    ClueFragment(help(" applies to.", ".")),
                ))),
                translation = help("Couldn't open the reading.", "Не удалось открыть текст."),
            )
            RETRY -> Sentence(
                parts = listOf(part("もう一度", "もういちど", "One more time.", "Ещё раз.")),
                connections = emptyList(),
                translation = help("Try again.", "Повторить попытку."),
            )
        }
    }
}

@Composable
internal fun ReadingStatus(
    failed: Boolean,
    onRetry: () -> Unit,
    onRetryClue: () -> Unit,
    modifier: Modifier,
    message: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (failed) {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painterResource(R.drawable.ic_reading_unavailable),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).padding(bottom = 4.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(Modifier.padding(top = 10.dp, bottom = 20.dp)) { message() }
                val retryLabel = stringResource(R.string.retry)
                Surface(
                    shape = ButtonDefaults.shape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Box(
                        Modifier.heightIn(min = 48.dp).combinedClickable(
                            role = Role.Button,
                            onClick = onRetry,
                            onLongClickLabel = stringResource(R.string.lookup_word, retryLabel),
                            onLongClick = onRetryClue,
                        ).padding(horizontal = 24.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(retryLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        } else {
            CircularProgressIndicator()
        }
    }
}
