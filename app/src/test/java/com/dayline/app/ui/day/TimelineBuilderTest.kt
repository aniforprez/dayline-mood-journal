package com.dayline.app.ui.day

import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.settings.TimelineOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class TimelineBuilderTest {
    private val day = LocalDate.of(2026, 11, 22)

    private fun entry(
        id: Long,
        time: LocalTime,
        date: LocalDate = day,
    ) = EntryEntity(id, date, time, "text $id", Instant.EPOCH, Instant.EPOCH)

    private fun checkin(
        id: Long,
        time: LocalTime,
        level: Int = 3,
        entryId: Long? = null,
        date: LocalDate = day,
    ) = MoodCheckinEntity(id, date, time, level, entryId)

    private fun keys(items: List<DayItem>) = items.map { it.key }

    @Test
    fun emptyInputsGiveAnEmptyTimeline() {
        assertEquals(emptyList<DayItem>(), TimelineBuilder.build(emptyList(), emptyList()))
    }

    @Test
    fun mergesEntriesAndCheckinsOldestFirstByTime() {
        val items =
            TimelineBuilder.build(
                entries = listOf(entry(1, LocalTime.of(13, 0)), entry(2, LocalTime.of(8, 0))),
                checkins = listOf(checkin(10, LocalTime.of(9, 30)), checkin(11, LocalTime.of(20, 0))),
            )
        assertEquals(listOf("e2", "c10", "e1", "c11"), keys(items))
    }

    @Test
    fun aLinkedCheckinHasNoRowAndItsLevelShowsOnTheEntry() {
        val items =
            TimelineBuilder.build(
                entries = listOf(entry(1, LocalTime.of(9, 0))),
                checkins = listOf(checkin(10, LocalTime.of(9, 0), level = 5, entryId = 1)),
            )
        val only = items.single() as DayItem.EntryItem
        assertEquals(5, only.moodLevel)
    }

    @Test
    fun anEntryWithoutACheckinHasNoMood() {
        val items = TimelineBuilder.build(listOf(entry(1, LocalTime.of(9, 0))), emptyList())
        assertNull((items.single() as DayItem.EntryItem).moodLevel)
    }

    @Test
    fun aCheckinLinkedToAnEntryOnAnotherDateStaysAsARowOnItsOwnDay() {
        val items =
            TimelineBuilder.build(
                entries = emptyList(),
                checkins = listOf(checkin(10, LocalTime.of(9, 0), level = 4, entryId = 77)),
            )
        val row = items.single() as DayItem.MoodCheckinItem
        assertEquals(10L, row.id)
        assertEquals(4, row.level)
        assertEquals(77L, row.linkedEntryId)
    }

    @Test
    fun tiesKeepAStableOrderCheckinsBeforeEntriesThenInputOrder() {
        val t = LocalTime.of(9, 0)
        val items =
            TimelineBuilder.build(
                entries = listOf(entry(5, t), entry(2, t)),
                checkins = listOf(checkin(9, t), checkin(3, t)),
            )
        assertEquals(listOf("c9", "c3", "e5", "e2"), keys(items))
    }

    @Test
    fun newestFirstIsExactlyTheOldestFirstListReversed() {
        val entries = listOf(entry(1, LocalTime.of(13, 0)), entry(2, LocalTime.of(8, 0)))
        val checkins = listOf(checkin(10, LocalTime.of(9, 30)), checkin(11, LocalTime.of(20, 0)))
        val oldestFirst = TimelineBuilder.build(entries, checkins, TimelineOrder.OLDEST_FIRST)
        val newestFirst = TimelineBuilder.build(entries, checkins, TimelineOrder.NEWEST_FIRST)
        assertEquals(listOf("c11", "e1", "c10", "e2"), keys(newestFirst))
        assertEquals(oldestFirst.reversed(), newestFirst)
    }

    @Test
    fun newestFirstMirrorsTheTieOrderToo() {
        val t = LocalTime.of(9, 0)
        val items =
            TimelineBuilder.build(
                entries = listOf(entry(5, t), entry(2, t)),
                checkins = listOf(checkin(9, t), checkin(3, t)),
                order = TimelineOrder.NEWEST_FIRST,
            )
        assertEquals(listOf("e2", "e5", "c3", "c9"), keys(items))
    }

    @Test
    fun oldestFirstIsTheDefault() {
        val entries = listOf(entry(1, LocalTime.of(13, 0)), entry(2, LocalTime.of(8, 0)))
        assertEquals(
            TimelineBuilder.build(entries, emptyList(), TimelineOrder.OLDEST_FIRST),
            TimelineBuilder.build(entries, emptyList()),
        )
    }
}
