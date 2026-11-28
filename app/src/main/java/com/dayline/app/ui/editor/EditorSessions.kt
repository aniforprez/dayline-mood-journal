package com.dayline.app.ui.editor

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

/**
 * The editor view models of the drawer, one per opening ("session"), kept across configuration changes (this holder
 * is itself held by the activity) and released when their session is over, so nothing of a closed drawer stays
 * alive: no database collector, no saved-state entry.
 *
 * A session's saved state is the editor's own (draft date, time, mood choice, and the text through the draft
 * store). [saveState] collects it for the live sessions only and [restore] hands it back after process death.
 */
class EditorSessions : ViewModel() {
    private class Live(
        val handle: SavedStateHandle,
        val viewModel: EditorViewModel,
    )

    private val live = LinkedHashMap<Long, Live>()
    private var restored: Bundle? = null

    /** The sessions whose view model is alive; a test hook. */
    val liveSessions: Set<Long> get() = live.keys.toSet()

    /** The state saved before the process died; used once, by the sessions asked for after it. */
    fun restore(state: Bundle?): EditorSessions {
        if (restored == null && live.isEmpty()) restored = state
        return this
    }

    /** The view model of [session]: the one already alive, or a new one made by [create] from its restored state. */
    fun obtain(
        session: Long,
        create: (SavedStateHandle) -> EditorViewModel,
    ): EditorViewModel =
        live
            .getOrPut(session) {
                // There is no public way to make a handle from restored values outside a view model factory, whose
                // route would keep the session's state in the activity's registry for good.
                @SuppressLint("VisibleForTests")
                val handle = SavedStateHandle()
                restored?.getBundle(session.toString()).toMap().forEach { (key, value) -> handle[key] = value }
                Live(handle, create(handle))
            }.viewModel

    /** Ends [session]: its view model stops working and its state is no longer saved. */
    fun release(session: Long) {
        live.remove(session)?.viewModel?.release()
        restored?.remove(session.toString())
    }

    fun releaseAll() {
        live.keys.toList().forEach(::release)
    }

    /** The state of every live session, to go with the activity's saved state. */
    fun saveState(): Bundle {
        val bundle = Bundle()
        live.forEach { (session, entry) -> bundle.putBundle(session.toString(), entry.snapshot()) }
        return bundle
    }

    override fun onCleared() {
        releaseAll()
    }

    /** The handle's plain values (strings, numbers, flags), after the view model has written its draft text. */
    private fun Live.snapshot(): Bundle {
        viewModel.saveDraft()
        val out = Bundle()
        handle.keys().forEach { key -> out.putValue(key, handle.get<Any>(key)) }
        return out
    }

    /** The values the editor keeps in its handle: strings, numbers and flags. */
    private fun Bundle.putValue(
        key: String,
        value: Any?,
    ) {
        when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
        }
    }

    @Suppress("DEPRECATION") // Bundle.get is the only untyped read; the values are the handle's own primitives.
    private fun Bundle?.toMap(): Map<String, Any?> = this?.keySet()?.associateWith { get(it) }.orEmpty()
}
