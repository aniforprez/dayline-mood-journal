package com.dayline.app.ui.quickentry

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.editor.DraftStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** What the quick drawer's Save does with the text and its draft, with a real database. */
@RunWith(RobolectricTestRunner::class)
class SaveQuickEntryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore
    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(today.atTime(20, 15).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        drafts = DraftStore(File(folder.root, "drafts"))
    }

    @After
    fun tearDown() {
        if (db.isOpen) db.close()
    }

    @Test
    fun savesOneEntryForNowAndDeletesTheDraft() =
        runBlocking {
            assertTrue(saveQuickEntry(repo, drafts, clock, "a quick note"))
            val entry = repo.allEntriesOnce().single()
            assertEquals("a quick note", entry.text)
            assertEquals(today, entry.date)
            assertEquals(LocalTime.of(20, 15), entry.time)
            assertNull(drafts.read(QUICK_ENTRY_DRAFT_ID))
        }

    @Test
    fun aFailedWriteReportsItAndKeepsTheTextAsTheDraft() =
        runBlocking {
            db.close()
            assertFalse(saveQuickEntry(repo, drafts, clock, "must not be lost"))
            assertEquals("must not be lost", drafts.read(QUICK_ENTRY_DRAFT_ID))
        }
}
