package com.dayline.app.ui.editor

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.quickentry.QUICK_ENTRY_DRAFT_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID

enum class EditorStatus { LOADING, READY, NOT_FOUND }

/** A check-in the entry can attach to: one tied to no entry, or the entry's own. */
data class CheckinOption(
    val id: Long,
    val level: Int,
    val time: LocalTime,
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
    /** The check-in the entry had when the editor opened, if any; null for a new entry or one without a mood. */
    val linkedMood: CheckinOption? = null,
    /** The user cleared [linkedMood]: Save deletes that check-in. Undo (or discarding) keeps it. */
    val moodCleared: Boolean = false,
    val hasChanges: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    /** The chosen date and time is later than now; saving was refused and nothing was written. */
    val saveInFuture: Boolean = false,
    val saved: Boolean = false,
) {
    val canSave: Boolean get() = status == EditorStatus.READY && hasChanges && !saving && !saved && text.isNotBlank()

    /** [options] to pick from: without the cleared mood, which is going to be deleted. */
    val offeredOptions: List<CheckinOption>
        get() = if (moodCleared) options.filter { it.id != linkedMood?.id } else options
}

private data class Baseline(
    val date: LocalDate,
    val time: LocalTime,
    val text: String,
    val choice: CheckinChoice,
)

/**
 * The editor for a new entry on [initialDate] ([entryId] null), starting with [initialText] if there is some, or an
 * existing one. Draft date, time and mood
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
    initialText: String = "",
) : ViewModel() {
    private val draftId: String =
        savedState.get<String>(KEY_DRAFT_ID) ?: UUID.randomUUID().toString().also { savedState[KEY_DRAFT_ID] = it }
    private val restored = savedState.get<Boolean>(KEY_HAS_DRAFT) == true
    private val lock = Any()

    @Volatile
    private var closed = false

    @Volatile
    private var ownCheckin: MoodCheckinEntity? = null

    /** The latest check-ins on offer and their day; null until the first arrive. */
    @Volatile
    private var offered: Pair<LocalDate, List<CheckinOption>>? = null
    private var baseline: Baseline
    private val dateFlow: MutableStateFlow<LocalDate>

    var ui: EditorUi by mutableStateOf(initialUi(initialDate))
        private set

    init {
        baseline = Baseline(ui.date, ui.time, "", CheckinChoice.None)
        dateFlow = MutableStateFlow(ui.date)
        savedState.setSavedStateProvider(KEY_PROVIDER) {
            saveDraft()
            Bundle()
        }
        if (entryId == null) {
            // Text carried in (the quick drawer's More) is taken only while the quick draft still holds exactly it:
            // a link that waited (behind the gate or an open editor) may meet a draft the tile's drawer has saved,
            // cleared or rewritten meanwhile, and taking the text then would duplicate or resurrect it.
            if (initialText.isNotEmpty() && !restored && drafts.read(QUICK_ENTRY_DRAFT_ID) == initialText) {
                // An unsaved draft like any typed text.
                synchronized(lock) { ui = ui.copy(text = initialText).derive() }
                persistDraft()
                // Its own draft is stored now, so the quick drawer's draft is no longer the only copy.
                saveDraft()
                drafts.delete(QUICK_ENTRY_DRAFT_ID)
            }
            applyDraft(null)?.let { synchronized(lock) { ui = it.derive() } }
            // A restored draft may be for another date than the one the screen was opened on.
            dateFlow.value = ui.date
        } else {
            viewModelScope.launch { load(entryId) }
        }
        observeOptions()
        // Never the draft in use (its file can be old when a screen is restored long after it was written), nor the
        // quick drawer's, which waits for its next opening.
        viewModelScope.launch(Dispatchers.IO) {
            drafts.prune(DRAFT_MAX_AGE_MILLIS, keepIds = listOf(draftId, QUICK_ENTRY_DRAFT_ID))
        }
    }

    private fun today(): LocalDate = LocalDate.now(clock)

    /** Now at full precision, so a new mood sorts correctly against check-ins that carry seconds. */
    private fun nowTime(): LocalTime = LocalDateTime.now(clock).toLocalTime()

    private fun initialUi(initialDate: LocalDate): EditorUi {
        val today = today()
        val date = if (initialDate.isAfter(today)) today else initialDate
        val now = nowTime()
        val status = if (entryId == null) EditorStatus.READY else EditorStatus.LOADING
        return EditorUi(status, entryId == null, date, now, "", CheckinChoice.None)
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
            moodCleared = savedState.get<Boolean>(KEY_CLEARED) == true && current.linkedMood != null,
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
                linkedMood = own?.let { CheckinOption(it.id, it.level, it.time) },
                date = entry.date,
                time = entry.time,
                text = entry.text,
                choice = ownChoice,
            )
        // A draft from before process death wins over the stored entry.
        val next = applyDraft(loaded) ?: loaded
        dateFlow.value = next.date
        // The options may have arrived while the entry loaded; keep them, not the empty list `next` started from.
        synchronized(lock) { ui = next.copy(options = ui.options).derive() }
        // Options that came while it was loading skipped the check; a restored choice may no longer be among them.
        offered?.takeIf { (day, _) -> day == next.date }?.let { (_, options) -> dropVanishedChoice(options) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeOptions() {
        viewModelScope.launch {
            dateFlow
                .flatMapLatest { day -> repository.checkinsFor(day).map { day to it } }
                .collect { (day, checkins) ->
                    // An emission for a date the editor has moved away from is out of date.
                    if (day != dateFlow.value) return@collect
                    val own = ownCheckin
                    // The entry's own check-in moves with its date, so it is listed on dates it is not stored on.
                    // On its stored date the database is the truth, and a deleted one must not stay listed.
                    val movedOwn = own != null && own.date != day && checkins.none { it.id == own.id }
                    val all = if (movedOwn && own != null) listOf(own) + checkins else checkins
                    // A check-in tied to another entry is never offered: check-ins do not move between entries.
                    val options =
                        all
                            .filter { it.entryId == null || it.entryId == entryId }
                            .map { CheckinOption(it.id, it.level, it.time) }
                    offered = day to options
                    dropVanishedChoice(options)
                }
        }
    }

    /** Applies [options]; an attached check-in that is no longer among them is reset instead of failing Save. */
    private fun dropVanishedChoice(options: List<CheckinOption>) {
        var reset = false
        synchronized(lock) {
            val choice = ui.choice
            val vanished =
                ui.status == EditorStatus.READY &&
                    !ui.saving &&
                    !ui.saved &&
                    choice is CheckinChoice.Attach &&
                    options.none { it.id == choice.checkinId }
            ui =
                if (vanished) {
                    reset = true
                    // If it was the entry's own mood that went, there is no linked mood left to show or clear.
                    val linked = ui.linkedMood?.takeUnless { it.id == choice.checkinId }
                    ui.copy(options = options, choice = CheckinChoice.None, linkedMood = linked).derive()
                } else {
                    ui.copy(options = options)
                }
        }
        if (reset && savedState.get<Boolean>(KEY_HAS_DRAFT) == true) persistDraft()
    }

    private fun EditorUi.derive(): EditorUi {
        val base = baseline
        val changed = date != base.date || time != base.time || choice != base.choice || text != base.text
        return copy(hasChanges = changed)
    }

    /** Applies a user edit: ignored while loading, saving or after saving; clears an earlier save error. */
    private fun edit(change: (EditorUi) -> EditorUi) {
        synchronized(lock) {
            val current = ui
            if (current.status != EditorStatus.READY || current.saving || current.saved) return
            ui = change(current).copy(saveFailed = false, saveInFuture = false).derive()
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
        savedState[KEY_CLEARED] = state.moodCleared
    }

    fun onTextChange(text: String) = edit { it.copy(text = text) }

    /** Ignores future dates. Resets an attached check-in that is not on the new date, except the entry's own. */
    fun onDateChange(date: LocalDate) {
        // Confirming the picker on the same date is not a change, so it must not touch the mood choice.
        if (date == ui.date || date.isAfter(today())) return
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

    /**
     * Ignores a time later than now on today. Picking the minute the time is already in keeps it as it is,
     * seconds included, so confirming the picker unchanged is not an edit.
     */
    fun onTimeChange(time: LocalTime) {
        if (ui.date == today() && time.isAfter(nowTime())) return
        if (time == ui.time.truncatedTo(ChronoUnit.MINUTES)) return
        edit { it.copy(time = time) }
    }

    fun onChoiceChange(choice: CheckinChoice) = edit { it.copy(choice = choice) }

    /** Marks the entry's own mood for deletion on Save and unselects it; nothing is written until then. */
    fun onClearMood() =
        edit { state ->
            if (state.linkedMood ==
                null
            ) {
                state
            } else {
                state.copy(moodCleared = true, choice = CheckinChoice.None)
            }
        }

    /** Takes back [onClearMood]: the entry's own mood is attached again, whatever was chosen meanwhile. */
    fun onUndoClearMood() =
        edit { state ->
            val own = state.linkedMood
            if (own == null ||
                !state.moodCleared
            ) {
                state
            } else {
                state.copy(moodCleared = false, choice = CheckinChoice.Attach(own.id))
            }
        }

    /** Saves once however often it is called; returns the job that does the write. */
    fun save(): Job {
        val (snapshot, at) = beginSave() ?: return Job().also { it.complete() }
        return viewModelScope.launch {
            try {
                val date = at.toLocalDate()
                val cleared = snapshot.linkedMood?.id?.takeIf { snapshot.moodCleared }
                repository.saveEntry(entryId, date, at.toLocalTime(), snapshot.text, snapshot.choice, cleared)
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

    /**
     * Marks the save as running and returns what to save and when, or null when there is nothing to start: it
     * cannot be saved, one is already running, or the user's own date and time is in the future (then
     * [EditorUi.saveInFuture] is set and nothing is written).
     */
    private fun beginSave(): Pair<EditorUi, LocalDateTime>? =
        synchronized(lock) {
            val snapshot = ui
            if (!snapshot.canSave) return@synchronized null
            val now = LocalDateTime.now(clock)
            val at = LocalDateTime.of(snapshot.date, snapshot.time)
            // An existing entry's own timestamp can look like the future after travel, DST or a clock
            // correction; only a date or time the user chose is held to the future rule.
            val untouched = snapshot.date == baseline.date && snapshot.time == baseline.time
            val saveAt =
                when {
                    !at.isAfter(now) || (untouched && entryId != null) -> at
                    // A new entry nobody dated is for now, whatever the clock says now.
                    untouched -> now
                    else -> null
                }
            ui =
                if (saveAt == null) {
                    snapshot.copy(saveInFuture = true, saveFailed = false)
                } else {
                    snapshot.copy(saving = true, saveFailed = false, saveInFuture = false)
                }
            saveAt?.let { snapshot to it }
        }

    /**
     * Writes the text of an unsaved draft to the draft store (it can be far larger than the saved-state limit); the
     * rest of the draft is in the saved-state handle already. Called whenever the state is saved.
     */
    fun saveDraft() {
        if (!closed && savedState.get<Boolean>(KEY_HAS_DRAFT) == true) drafts.write(draftId, ui.text)
    }

    /** Drops the unsaved draft; the screen then leaves. */
    fun discard() = close()

    /** True once [release] has run: its coroutines (the load, the options collector) are cancelled. */
    @Volatile
    var released = false
        private set

    /**
     * Ends this view model's work when its drawer session is over (the owner here is not a store that clears it):
     * cancels what it launched, so no database collector outlives the session.
     */
    fun release() {
        released = true
        viewModelScope.cancel()
    }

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
        private const val KEY_CLEARED = "moodCleared"
        private const val KEY_PROVIDER = "draftText"
        private const val CHOICE_NONE = "none"
        private const val CHOICE_ATTACH = "attach"
        private const val CHOICE_NEW = "new"
        private const val DRAFT_MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
