package com.dayline.app.data.db

import androidx.room.Embedded

/** A found entry and the level of its linked check-in, or null when it has none. */
data class SearchResult(
    @Embedded val entry: EntryEntity,
    val level: Int?,
)
