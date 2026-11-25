package com.dayline.app.data

import com.dayline.app.data.db.EntryEntity

/** What an entry's mood row says on Save: no check-in, one that exists, or a new one at the entry's time. */
sealed interface CheckinChoice {
    data object None : CheckinChoice

    data class Attach(
        val checkinId: Long,
    ) : CheckinChoice

    data class New(
        val level: Int,
    ) : CheckinChoice
}

/** A deleted entry and the check-in it was linked to, kept so Undo can restore both. */
data class DeletedEntry(
    val entry: EntryEntity,
    val checkinId: Long?,
)
