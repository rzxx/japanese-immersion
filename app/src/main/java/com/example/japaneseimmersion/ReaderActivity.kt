package com.example.japaneseimmersion

import android.content.Intent
import android.content.pm.ShortcutManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.concurrent.thread

class ReaderActivity : ImmersionActivity() {
    private val destinations = mutableStateListOf(DailyDestination.READING)
    private var library by mutableStateOf<ReadingLibrary?>(null)
    private var past by mutableStateOf<Edition?>(null)
    private var failed by mutableStateOf(false)
    private var pastFailed by mutableStateOf(false)
    private var help by mutableStateOf<ReadingHelp?>(null)
    private var today by mutableStateOf(LocalDate.now(ZoneOffset.UTC))
    private var language by mutableStateOf(HelpLanguage.ENGLISH)
    private var refreshing = false
    private var pastDate by mutableStateOf<LocalDate?>(null)
    private var archiveRequest = 0
    private val dayChangeHandler = Handler(Looper.getMainLooper())
    private val dayChange = Runnable {
        refreshEdition()
        scheduleDayChange()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = HelpLanguage.read(this)
        if (intent.action != ReadingReminders.OPEN_READING) {
            savedInstanceState?.getString(PAST_DATE)?.let { pastDate = LocalDate.parse(it) }
            savedInstanceState?.getStringArrayList(DESTINATIONS)?.forEach {
                destinations.add(DailyDestination.valueOf(it))
            }
        }
        setContent {
            ImmersionTheme {
                DailyNavigation(
                    destinations = destinations,
                    today = today,
                    pastDate = pastDate,
                    language = language,
                    library = library,
                    past = past,
                    failed = failed,
                    pastFailed = pastFailed,
                    help = help,
                    onHelp = { help = it },
                    onRetry = ::refreshEdition,
                    onRetryPast = { pastDate?.let { loadPast(it, refresh = true) } },
                    onKanji = ::openKanji,
                    onArchive = ::openArchive,
                    onDate = ::openPast,
                    onBack = ::goBack,
                    onSettings = { startActivity(Intent(this, ReminderSettingsActivity::class.java)) },
                )
            }
        }
        thread(name = "legacy-shortcut", block = ::removeOldShortcut)
    }

    override fun onStart() {
        super.onStart()
        refreshEdition()
        scheduleDayChange()
    }

    override fun onStop() {
        dayChangeHandler.removeCallbacks(dayChange)
        super.onStop()
    }

    private fun scheduleDayChange() {
        val nextMidnight = LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC)
        val delay = nextMidnight.toInstant().toEpochMilli() - System.currentTimeMillis()
        dayChangeHandler.postDelayed(dayChange, delay.coerceAtLeast(1L))
    }

    private fun refreshEdition() {
        val requestedDay = LocalDate.now(ZoneOffset.UTC)
        if (today != requestedDay) {
            today = requestedDay
            library = library?.copy(edition = null)
            if (DailyDestination.PAST_READING !in destinations) help = null
        }
        if (refreshing) return
        refreshing = true
        failed = false
        language = HelpLanguage.read(this)
        val date = pastDate.takeIf { DailyDestination.PAST_READING in destinations }
        if (date != null && past == null) pastFailed = false
        val request = archiveRequest
        loadEdition(
            read = {
                val current = today(requestedDay)
                current to date?.let { runCatching { onDate(it) }.getOrNull() }
            },
            onFailure = {
                refreshing = false
                if (requestedDay != LocalDate.now(ZoneOffset.UTC)) {
                    refreshEdition()
                    return@loadEdition
                }
                failed = true
                if (date != null && request == archiveRequest && past == null) pastFailed = true
            },
        ) { (current, refreshedPast) ->
            refreshing = false
            if (requestedDay != LocalDate.now(ZoneOffset.UTC) || language != HelpLanguage.read(this)) {
                refreshEdition()
                return@loadEdition
            }
            val showingPast = DailyDestination.PAST_READING in destinations
            if (!showingPast && library?.edition != current.edition) help = null
            library = current
            failed = current.edition == null
            if (showingPast && date == pastDate && request == archiveRequest) {
                if (refreshedPast != null && refreshedPast != past) {
                    help = null
                    past = refreshedPast
                }
                pastFailed = past == null
            }
        }
    }

    private fun openKanji() {
        if (destinations.last() != DailyDestination.KANJI) destinations.add(DailyDestination.KANJI)
    }

    private fun openArchive() {
        if (destinations.last() != DailyDestination.READING || library?.dates.isNullOrEmpty()) return
        destinations.add(DailyDestination.ARCHIVE)
        refreshEdition()
    }

    private fun openPast(date: LocalDate) {
        if (destinations.last() != DailyDestination.ARCHIVE) return
        help = null
        past = null
        pastDate = date
        destinations.add(DailyDestination.PAST_READING)
        loadPast(date)
    }

    private fun loadPast(date: LocalDate, refresh: Boolean = false) {
        val request = ++archiveRequest
        pastFailed = false
        loadEdition(
            read = { onDate(date, refresh = refresh) },
            onFailure = { if (archiveRequest == request) pastFailed = true },
        ) { edition ->
            if (archiveRequest != request) return@loadEdition
            if (edition.language != HelpLanguage.read(this)) {
                loadPast(date)
                return@loadEdition
            }
            past = edition
        }
    }

    private fun goBack() {
        if (destinations.size <= 1) return
        when (destinations.removeAt(destinations.lastIndex)) {
            DailyDestination.PAST_READING -> {
                archiveRequest++
                help = null
            }
            else -> Unit
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ReadingReminders.OPEN_READING) {
            while (destinations.size > 1) goBack()
            refreshEdition()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(PAST_DATE, pastDate?.toString())
        outState.putStringArrayList(DESTINATIONS, ArrayList(destinations.drop(1).map { it.name }))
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
        const val DESTINATIONS = "destinations"
        const val PAST_DATE = "past_date"
    }
}
