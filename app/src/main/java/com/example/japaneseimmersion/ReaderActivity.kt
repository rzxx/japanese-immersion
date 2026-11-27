package com.example.japaneseimmersion

import android.content.Intent
import android.content.pm.ShortcutManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import kotlin.concurrent.thread

class ReaderActivity : ImmersionActivity() {
    private val destinations = mutableStateListOf(DailyDestination.READING)
    private var edition by mutableStateOf<Edition?>(null)
    private var failed by mutableStateOf(false)
    private var help by mutableStateOf<ReadingHelp?>(null)
    private var loadingDay: LocalDate? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean(KANJI_SELECTED) == true &&
            intent.action != ReadingReminders.OPEN_READING) {
            destinations.add(DailyDestination.KANJI)
        }
        setContent {
            ImmersionTheme {
                DailyNavigation(
                    destinations = destinations,
                    edition = edition,
                    failed = failed,
                    help = help,
                    onHelp = { help = it },
                    onRetry = ::refreshEdition,
                    onKanji = ::openKanji,
                    onBack = ::returnToReading,
                    onSettings = { startActivity(Intent(this, ReminderSettingsActivity::class.java)) },
                )
            }
        }
        thread(name = "legacy-shortcut", block = ::removeOldShortcut)
    }

    override fun onStart() {
        super.onStart()
        refreshEdition()
    }

    private fun refreshEdition() {
        val day = LocalDate.now()
        if (loadingDay == day || edition?.date == day) return
        loadingDay = day
        failed = false
        loadEdition(onFailure = {
            if (loadingDay == day) {
                loadingDay = null
                failed = true
            }
        }) { next ->
            if (loadingDay != day) return@loadEdition
            loadingDay = null
            if (edition == next) return@loadEdition
            help = null
            edition = next
        }
    }

    private fun openKanji() {
        if (destinations.size == 1) destinations.add(DailyDestination.KANJI)
    }

    private fun returnToReading() {
        if (destinations.size > 1) destinations.removeAt(destinations.lastIndex)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ReadingReminders.OPEN_READING) {
            returnToReading()
            refreshEdition()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KANJI_SELECTED, destinations.last() == DailyDestination.KANJI)
        super.onSaveInstanceState(outState)
    }

    private fun removeOldShortcut() {
        val manager = getSystemService(ShortcutManager::class.java) ?: return
        val id = "daily-kanji"
        if (manager.dynamicShortcuts.any { it.id == id } || manager.pinnedShortcuts.any { it.id == id }) {
            manager.disableShortcuts(listOf(id))
        }
    }

    private companion object {
        const val KANJI_SELECTED = "kanji_selected"
    }
}
