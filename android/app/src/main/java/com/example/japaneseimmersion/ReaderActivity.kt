package com.example.japaneseimmersion

import android.content.Intent
import android.content.pm.ShortcutManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.concurrent.thread

class ReaderActivity : ImmersionActivity() {
    private val session by viewModels<ReaderSession> { viewModelFactory { initializer { ReaderSession() } } }
    private val destinations get() = session.destinations
    private var library by mutableStateOf<ReadingLibrary?>(null)
    private var selectedEdition by mutableStateOf<Edition?>(null)
    private var failed by mutableStateOf(false)
    private var selectionFailed by mutableStateOf(false)
    private var help by mutableStateOf<ReadingHelp?>(null)
    private var today by mutableStateOf(LocalDate.now(ZoneOffset.UTC))
    private var language by mutableStateOf(HelpLanguage.ENGLISH)
    private var refreshing = false
    private var selectionRequest = 0
    private val appLifecycle = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (session.selectedDate != null) resetReader()
            else if (session.translations != null) {
                session.translations = null
                help = null
            }
        }
    }
    private val dayChangeHandler = Handler(Looper.getMainLooper())
    private val dayChange = Runnable {
        refreshEdition()
        scheduleDayChange()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = HelpLanguage.read(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLifecycle)
        setContent {
            ImmersionTheme {
                val selectedDate = session.selectedDate
                val date = selectedDate ?: library?.latestDate ?: library?.edition?.date ?: today
                val edition = if (selectedDate == null) library?.edition else selectedEdition
                DailyNavigation(
                    destinations = destinations,
                    date = date,
                    dates = library?.dates,
                    language = language,
                    edition = edition,
                    failed = if (selectedDate == null) failed else selectionFailed,
                    kanjiTitle = if (date == today) R.string.daily_kanji else R.string.edition_kanji,
                    help = help,
                    onHelp = { help = it },
                    translatedSentences = session.translations?.takeIf { edition != null && it.matches(edition) }
                        ?.sentences.orEmpty(),
                    onTranslatedSentences = { sentences ->
                        if (edition != null) {
                            session.translations = sentences.takeIf { it.isNotEmpty() }?.let {
                                SentenceTranslations(edition.date, edition.revision, it)
                            }
                        }
                    },
                    onRetry = ::refreshEdition,
                    onKanji = ::openKanji,
                    onArchive = ::openArchive,
                    onDate = ::pickEdition,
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

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(appLifecycle)
        super.onDestroy()
    }

    private fun scheduleDayChange() {
        val nextMidnight = LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC)
        val delay = nextMidnight.toInstant().toEpochMilli() - System.currentTimeMillis()
        dayChangeHandler.postDelayed(dayChange, delay.coerceAtLeast(1L))
    }

    private fun refreshEdition() {
        if (refreshing) return
        val requestedDay = LocalDate.now(ZoneOffset.UTC)
        today = requestedDay
        refreshing = true
        failed = false
        language = HelpLanguage.read(this)
        val selectedDate = session.selectedDate
        if (selectedDate != null && selectedEdition == null) selectionFailed = false
        val request = selectionRequest
        loadEdition(
            read = {
                val current = latest(requestedDay)
                current to selectedDate?.let { runCatching { onDate(it) }.getOrNull() }
            },
            onFailure = {
                refreshing = false
                if (requestedDay != LocalDate.now(ZoneOffset.UTC)) {
                    refreshEdition()
                    return@loadEdition
                }
                failed = true
                if (selectedDate != null && request == selectionRequest && selectedEdition == null) selectionFailed = true
            },
        ) { (current, refreshedSelection) ->
            refreshing = false
            if (requestedDay != LocalDate.now(ZoneOffset.UTC) || language != HelpLanguage.read(this)) {
                refreshEdition()
                return@loadEdition
            }
            if (session.selectedDate == null) {
                if (library?.edition != current.edition) help = null
                current.edition?.let(::discardOldTranslations)
            }
            library = current
            failed = current.edition == null
            if (selectedDate != null && request == selectionRequest) {
                refreshedSelection?.let(::showSelectedEdition)
                selectionFailed = selectedEdition == null
            }
        }
    }

    private fun openKanji() {
        if (destinations.last() == DailyDestination.READING) destinations.add(DailyDestination.KANJI)
    }

    private fun openArchive() {
        if (destinations.last() != DailyDestination.READING || library?.dates.isNullOrEmpty()) return
        destinations.add(DailyDestination.ARCHIVE)
        refreshEdition()
    }

    private fun pickEdition(date: LocalDate) {
        if (destinations.last() != DailyDestination.ARCHIVE) return
        selectEdition(date.takeUnless { it == library?.latestDate })
        goBack()
    }

    private fun selectEdition(date: LocalDate?) {
        if (date == session.selectedDate) return
        session.selectedDate = date
        session.translations = null
        selectionRequest++
        help = null
        selectedEdition = null
        selectionFailed = false
        if (date != null) loadSelectedEdition(date)
    }

    private fun loadSelectedEdition(date: LocalDate) {
        val request = selectionRequest
        loadEdition(
            read = { onDate(date) },
            onFailure = { if (request == selectionRequest && selectedEdition == null) selectionFailed = true },
        ) { edition ->
            if (request != selectionRequest) return@loadEdition
            if (edition.language != HelpLanguage.read(this)) {
                loadSelectedEdition(date)
                return@loadEdition
            }
            showSelectedEdition(edition)
        }
    }

    private fun showSelectedEdition(edition: Edition) {
        val current = selectedEdition
        if (current?.language == edition.language && current.revision > edition.revision) return
        if (current != edition) help = null
        discardOldTranslations(edition)
        selectedEdition = edition
        selectionFailed = false
    }

    private fun goBack() {
        if (destinations.size > 1) destinations.removeAt(destinations.lastIndex)
    }

    private fun resetReader() {
        selectEdition(null)
        session.translations = null
        help = null
        goBack()
    }

    private fun discardOldTranslations(edition: Edition) {
        if (session.translations?.matches(edition) == false) session.translations = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ReadingReminders.OPEN_READING) {
            resetReader()
            refreshEdition()
        }
    }

    private fun removeOldShortcut() {
        val manager = getSystemService(ShortcutManager::class.java) ?: return
        val id = "daily-kanji"
        if (manager.dynamicShortcuts.any { it.id == id } || manager.pinnedShortcuts.any { it.id == id }) {
            manager.disableShortcuts(listOf(id))
        }
    }

    private class ReaderSession : ViewModel() {
        val destinations = mutableStateListOf(DailyDestination.READING)
        var selectedDate by mutableStateOf<LocalDate?>(null)
        var translations by mutableStateOf<SentenceTranslations?>(null)
    }

    private data class SentenceTranslations(val date: LocalDate, val revision: Int, val sentences: Set<Int>) {
        fun matches(edition: Edition): Boolean = date == edition.date && revision == edition.revision
    }
}
