package com.dayline.app.ui.editor

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID

enum class EditorStatus { LOADING, READY, NOT_FOUND }

/** A check-in the entry can attach to. [linkedElsewhere] means attaching it moves it off another entry. */
data class CheckinOption(
    val id: Long,
    val level: Int,
    val time: LocalTime,
    val linkedElsewhere: Boolean,
)

data class EditorUi(
    val status: EditorStatus,
    val isNew: Boolean,
    val date: LocalDate,
    val time: LocalTime,
    val text: String,
    val choice: CheckinChoice,
    /** Check-ins of [date], plus the entry's own linked one, which moves with it. */
    val options: List<CheckinOption> = emptyList(),
    /** Latest allowed date and, on that date, latest allowed time. */
    val today: LocalDate,
    val now: LocalTime,
    val hasChanges: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val saved: Boolean = false,
) {
    val canSave: Boolean get() = status == EditorStatus.READY && hasChanges && !saving && !saved && text.isNotBlank()
}

private data class Baseline(
    val date: LocalDate,
    val time: LocalTime,
    val text: String,
    val choice: CheckinChoice,
)

/**
 * The editor for a new entry on [initialDate] ([entryId] null) or an existing one. Draft date, time and mood
 * choice go in the [SavedStateHandle]; the text goes to [drafts] when the state is saved, because it can be
 * far larger than the saved-state limit. Nothing is written to the database until [save].
 */
@Suppress("TooManyFunctions") // One screen's state machine; splitting it would only scatter the draft rules.
class EditorViewModel(
    private val repository: JournalRepository,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
    private val drafts: DraftStore,
    private val entryId: Long?,
    initialDate: LocalDate,
) : ViewModel() {
    private val draftId: String =
        savedState.get<String>(KEY_DRAFT_ID) ?: UUID.randomUUID().toString().also { savedState[KEY_DRAFT_ID] = it }
    private val restored = savedState.get<Boolean>(KEY_HAS_DRAFT) == true
    private val lock = Any()

    @Volatile
    private var closed = false

    @Volatile
    private var ownCheckin: MoodCheckinEntity? = null
    private var baseline: Baseline
    private val dateFlow: MutableStateFlow<LocalDate>

    var ui: EditorUi by mutableStateOf(initialUi(initialDate))
        private set

    init {
        baseline = Baseline(ui.date, ui.time, "", CheckinChoice.None)
        dateFlow = MutableStateFlow(ui.date)
        savedState.setSavedStateProvider(KEY_PROVIDER) {
            if (!closed && savedState.get<Boolean>(KEY_HAS_DRAFT) == true) drafts.write(draftId, ui.text)
            Bundle()
        }
        if (entryId == null) {
            applyDraft(null)?.let { synchronized(lock) { ui = it.derive() } }
        } else {
            viewModelScope.launch { load(entryId) }
        }
        observeOptions()
        viewModelScope.launch(Dispatchers.IO) { drafts.prune(DRAFT_MAX_AGE_MILLIS) }
    }

    private fun today(): LocalDate = LocalDate.now(clock)

    private fun nowTime(): LocalTime = LocalDateTime.now(clock).toLocalTime().truncatedTo(ChronoUnit.MINUTES)

    private fun initialUi(initialDate: LocalDate): EditorUi {
        val today = today()
        val date = if (initialDate.isAfter(today)) today else initialDate
        val now = nowTime()
        val status = if (entryId == null) EditorStatus.READY else EditorStatus.LOADING
        return EditorUi(status, entryId == null, date, now, "", CheckinChoice.None, today = today, now = now)
    }

    /** The restored draft laid over [base] (a loaded entry's values or the new-entry defaults), if there is one. */
    private fun applyDraft(base: EditorUi?): EditorUi? {
        val current = base ?: ui
        if (!restored) return base
        val date = savedState.get<String>(KEY_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val seconds = savedState.get<Int>(KEY_TIME)?.toLong()
        val time = seconds?.let { runCatching { LocalTime.ofSecondOfDay(it) }.getOrNull() }
        val choice = restoreChoice()
        return current.copy(
            date = date ?: current.date,
            time = time ?: current.time,
            text = drafts.read(draftId) ?: current.text,
            choice = choice ?: current.choice,
        )
    }

    private fun restoreChoice(): CheckinChoice? {
        val arg = savedState.get<Long>(KEY_CHOICE_ARG) ?: return null
        return when (savedState.get<String>(KEY_CHOICE_KIND)) {
            CHOICE_ATTACH -> CheckinChoice.Attach(arg)
            CHOICE_NEW -> CheckinChoice.New(arg.toInt())
            CHOICE_NONE -> CheckinChoice.None
            else -> null
        }
    }

    private suspend fun load(id: Long) {
        val entry = repository.getEntry(id)
        if (entry == null) {
            synchronized(lock) { ui = ui.copy(status = EditorStatus.NOT_FOUND) }
            return
        }
        val own = repository.checkinForEntry(id)
        ownCheckin = own
        val ownChoice = own?.let { CheckinChoice.Attach(it.id) } ?: CheckinChoice.None
        baseline = Baseline(entry.date, entry.time, entry.text, ownChoice)
        val loaded =
            ui.copy(
                status = EditorStatus.READY,
                date = entry.date,
                time = entry.time,
                text = entry.text,
                choice = ownChoice,
            )
        // A draft from before process death wins over the stored entry.
        val next = applyDraft(loaded) ?: loaded
        dateFlow.value = next.date
        synchronized(lock) { ui = next.derive() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeOptions() {
        viewModelScope.launch {
            dateFlow.flatMapLatest { repository.checkinsFor(it) }.collect { checkins ->
                val own = ownCheckin
                val all = if (own != null && checkins.none { it.id == own.id }) listOf(own) + checkins else checkins
                val options =
                    all.map { CheckinOption(it.id, it.level, it.time, it.entryId != null && it.entryId != entryId) }
                synchronized(lock) { ui = ui.copy(options = options) }
            }
        }
    }

    private fun EditorUi.derive(): EditorUi {
        val base = baseline
        val changed = date != base.date || time != base.time || choice != base.choice || text != base.text
        return copy(today = today(), now = nowTime(), hasChanges = changed)
    }

    /** Applies a user edit: ignored while loading, saving or after saving; clears an earlier save error. */
    private fun edit(change: (EditorUi) -> EditorUi) {
        synchronized(lock) {
            val current = ui
            if (current.status != EditorStatus.READY || current.saving || current.saved) return
            ui = change(current).copy(saveFailed = false).derive()
        }
        persistDraft()
    }

    private fun persistDraft() {
        val state = ui
        savedState[KEY_HAS_DRAFT] = true
        savedState[KEY_DATE] = state.date.toString()
        savedState[KEY_TIME] = state.time.toSecondOfDay()
        val (kind, arg) =
            when (val choice = state.choice) {
                CheckinChoice.None -> CHOICE_NONE to 0L
                is CheckinChoice.Attach -> CHOICE_ATTACH to choice.checkinId
                is CheckinChoice.New -> CHOICE_NEW to choice.level.toLong()
            }
        savedState[KEY_CHOICE_KIND] = kind
        savedState[KEY_CHOICE_ARG] = arg
    }

    fun onTextChange(text: String) = edit { it.copy(text = text) }

    /** Ignores future dates. Resets an attached check-in that is not on the new date, except the entry's own. */
    fun onDateChange(date: LocalDate) {
        if (date.isAfter(today())) return
        edit { state ->
            val choice = state.choice
            val doesNotFit = choice is CheckinChoice.Attach && choice.checkinId != ownCheckin?.id
            val now = nowTime()
            val future = date == today() && state.time.isAfter(now)
            state.copy(
                date = date,
                time = if (future) now else state.time,
                choice = if (doesNotFit) CheckinChoice.None else choice,
            )
        }
        dateFlow.value = date
    }

    /** Ignores a time later than now on today. */
    fun onTimeChange(time: LocalTime) {
        if (ui.date == today() && time.isAfter(nowTime())) return
        edit { it.copy(time = time) }
    }

    fun onChoiceChange(choice: CheckinChoice) = edit { it.copy(choice = choice) }

    /** Saves once however often it is called; returns the job that does the write. */
    fun save(): Job {
        val snapshot: EditorUi
        synchronized(lock) {
            snapshot = ui
            if (!snapshot.canSave) return Job().also { it.complete() }
            ui = snapshot.copy(saving = true, saveFailed = false)
        }
        return viewModelScope.launch {
            try {
                val at = LocalDateTime.of(snapshot.date, snapshot.time)
                check(!at.isAfter(LocalDateTime.now(clock))) { "In the future" }
                repository.saveEntry(entryId, snapshot.date, snapshot.time, snapshot.text, snapshot.choice)
                close()
                synchronized(lock) { ui = ui.copy(saving = false, saved = true, hasChanges = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The text stays on screen and in the draft; the screen shows a generic error.
                synchronized(lock) { ui = ui.copy(saving = false, saveFailed = true) }
            }
        }
    }

    /** Drops the unsaved draft; the screen then leaves. */
    fun discard() = close()

    private fun close() {
        closed = true
        drafts.delete(draftId)
    }

    companion object {
        private const val KEY_DRAFT_ID = "draftId"
        private const val KEY_HAS_DRAFT = "hasDraft"
        private const val KEY_DATE = "date"
        private const val KEY_TIME = "time"
        private const val KEY_CHOICE_KIND = "choiceKind"
        private const val KEY_CHOICE_ARG = "choiceArg"
        private const val KEY_PROVIDER = "draftText"
        private const val CHOICE_NONE = "none"
        private const val CHOICE_ATTACH = "attach"
        private const val CHOICE_NEW = "new"
        private const val DRAFT_MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000

        fun factory(
            repository: JournalRepository,
            clock: Clock,
            drafts: DraftStore,
            entryId: Long?,
            date: LocalDate,
        ) = viewModelFactory {
            initializer { EditorViewModel(repository, clock, createSavedStateHandle(), drafts, entryId, date) }
        }
    }
}
