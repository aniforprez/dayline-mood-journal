package com.dayline.app.shortcut

import android.content.Context
import android.content.Intent
import com.dayline.app.MainActivity
import com.dayline.app.ui.quickmood.QuickMoodActivity
import java.time.DateTimeException
import java.time.LocalDate

/** Where a link into the app asks to go. */
sealed interface DeepLinkRequest {
    /** The editor for a new entry today, over whatever is showing. */
    data object NewEntry : DeepLinkRequest

    /** The Day screen for [date]. */
    data class Day(
        val date: LocalDate,
    ) : DeepLinkRequest

    /** The editor for the entry with [id]. */
    data class Entry(
        val id: Long,
    ) : DeepLinkRequest

    /** The Home tab. */
    data object Home : DeepLinkRequest
}

/**
 * The intents that open the app at a place, and the one parser of them. Every intent names [MainActivity] explicitly
 * and carries its own action and extras, so it is also what a launcher shortcut or the tile can fire. [parse] trusts
 * nothing: an unknown action or a bad extra is no link.
 */
object DeepLinks {
    const val ACTION_NEW_ENTRY = "com.dayline.app.action.NEW_ENTRY"
    const val ACTION_DAY = "com.dayline.app.action.DAY"
    const val ACTION_ENTRY = "com.dayline.app.action.ENTRY"
    const val ACTION_HOME = "com.dayline.app.action.HOME"

    /** Opens the faces dialog, which is its own activity and never goes through [MainActivity]. */
    const val ACTION_QUICK_MOOD = "com.dayline.app.action.QUICK_MOOD"

    const val EXTRA_DATE = "com.dayline.app.extra.DATE"
    const val EXTRA_ID = "com.dayline.app.extra.ENTRY_ID"
    private const val EXTRA_HANDLED = "com.dayline.app.extra.HANDLED"

    fun newEntryIntent(context: Context): Intent = link(context, ACTION_NEW_ENTRY)

    fun dayIntent(
        context: Context,
        date: LocalDate,
    ): Intent = link(context, ACTION_DAY).putExtra(EXTRA_DATE, date.toString())

    fun entryIntent(
        context: Context,
        id: Long,
    ): Intent = link(context, ACTION_ENTRY).putExtra(EXTRA_ID, id)

    fun homeIntent(context: Context): Intent = link(context, ACTION_HOME)

    /** For the launcher shortcut; the system starts it in the dialog's own task, over the launcher. */
    fun quickMoodIntent(context: Context): Intent =
        Intent(ACTION_QUICK_MOOD).setClass(context, QuickMoodActivity::class.java)

    /**
     * The request [intent] makes, once: a handled link is marked as handled on the intent so that a recreated
     * activity does not repeat it. An activity brought back from Recents keeps its old intent, which is not a new
     * request, so that asks for nothing (and is marked as well).
     */
    fun parse(intent: Intent): DeepLinkRequest? {
        val spent = intent.getBooleanExtra(EXTRA_HANDLED, false)
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val request = if (spent || fromHistory) null else read(intent)
        // A marker and not a cleared action, so the intent still names what started the activity (an
        // ActivityScenario, for one, matches the activity to its start intent by action and component).
        if (intent.action in LINK_ACTIONS) intent.putExtra(EXTRA_HANDLED, true)
        return request
    }

    private fun read(intent: Intent): DeepLinkRequest? =
        when (intent.action) {
            ACTION_NEW_ENTRY -> DeepLinkRequest.NewEntry
            ACTION_HOME -> DeepLinkRequest.Home
            ACTION_DAY -> intent.getStringExtra(EXTRA_DATE)?.let(::parseDate)?.let { DeepLinkRequest.Day(it) }
            ACTION_ENTRY ->
                intent
                    .takeIf { it.getLongExtra(EXTRA_ID, NO_ID) > NO_ID }
                    ?.let { DeepLinkRequest.Entry(it.getLongExtra(EXTRA_ID, NO_ID)) }
            else -> null
        }

    private fun parseDate(text: String): LocalDate? =
        try {
            LocalDate.parse(text)
        } catch (_: DateTimeException) {
            null
        }

    private fun link(
        context: Context,
        action: String,
    ): Intent =
        Intent(action)
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private val LINK_ACTIONS = setOf(ACTION_NEW_ENTRY, ACTION_DAY, ACTION_ENTRY, ACTION_HOME)

    // Entry ids start at 1, so zero and below are never an entry.
    private const val NO_ID = 0L
}
