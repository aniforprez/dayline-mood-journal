package com.dayline.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class JournalRepositorySearchTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val day = LocalDate.of(2026, 11, 22)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun found(query: String): List<String> = repo.search(query).first().map { it.entry.text }

    @Test
    fun emptyAndBlankQueriesGiveNothing() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "anything")
            assertTrue(found("").isEmpty())
            assertTrue(found("   ").isEmpty())
        }

    @Test
    fun aQueryMatchesAnywhereInTheTextNewestFirst() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Moved house")
            repo.addEntry(day.plusDays(1), LocalTime.of(8, 0), "remove the tile")
            repo.addEntry(day, LocalTime.of(10, 0), "unrelated")
            assertEquals(listOf("remove the tile", "Moved house"), found("move"))
            assertEquals(listOf("remove the tile", "Moved house"), found("ove"))
        }

    @Test
    fun resultsAreNewestFirstByDateThenTimeThenId() =
        runTest {
            val oldest = repo.addEntry(day, LocalTime.of(9, 0), "note a")
            val sameTimeFirst = repo.addEntry(day, LocalTime.of(12, 0), "note b")
            val sameTimeSecond = repo.addEntry(day, LocalTime.of(12, 0), "note c")
            val newest = repo.addEntry(day.plusDays(1), LocalTime.of(1, 0), "note d")
            assertEquals(
                listOf(newest, sameTimeSecond, sameTimeFirst, oldest),
                repo.search("note").first().map { it.entry.id },
            )
        }

    @Test
    fun caseAndAccentsAreFoldedBothWays() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Café au lait")
            repo.addEntry(day, LocalTime.of(10, 0), "cafe noir")
            val both = listOf("cafe noir", "Café au lait")
            assertEquals(both, found("cafe"))
            assertEquals(both, found("CAFÉ"))
            assertEquals(both, found("café"))
            assertEquals(both, found("caf"))
        }

    @Test
    fun aQueryMatchesInsideAWordIncludingAccentedOnes() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Café")
            assertEquals(listOf("Café"), found("afé"))
            assertEquals(listOf("Café"), found("afe"))
        }

    @Test
    fun everyWordMustAppearInAnyOrder() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Walked with Sam")
            repo.addEntry(day, LocalTime.of(10, 0), "Sam called")
            repo.addEntry(day, LocalTime.of(11, 0), "A walk alone")
            assertEquals(listOf("Walked with Sam"), found("sam walk"))
            assertEquals(listOf("Walked with Sam"), found("WALK   sa"))
            assertEquals(listOf("Walked with Sam"), found("  walk with  "))
            assertTrue(found("sam sandwich").isEmpty())
        }

    @Test
    fun wordsMatchAcrossLineBreaksAndDoubleSpaces() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Walked\nwith  Sam")
            assertEquals(listOf("Walked\nwith  Sam"), found("sam walked"))
            assertEquals(listOf("Walked\nwith  Sam"), found("\"walked with\""))
        }

    @Test
    fun aRepeatedWordIsNotRequiredTwice() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Sam came")
            assertEquals(listOf("Sam came"), found("sam sam SAM"))
        }

    @Test
    fun aQuotedPhraseNeedsTheWordsTogetherAndInOrder() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Went for a walk with Sam")
            repo.addEntry(day, LocalTime.of(10, 0), "Sam took a walk, with Kim")
            assertEquals(listOf("Went for a walk with Sam"), found("\"walk with\""))
            assertTrue(found("\"with walk\"").isEmpty())
        }

    @Test
    fun aPhraseAndAWordBothMustMatch() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Went for a walk with Sam")
            repo.addEntry(day, LocalTime.of(10, 0), "A walk with Kim")
            assertEquals(listOf("Went for a walk with Sam"), found("\"walk with\" sam"))
            assertEquals(listOf("Went for a walk with Sam"), found("sam \"WALK WITH\""))
        }

    @Test
    fun curlyQuotesAndUnclosedQuotesMakePhrasesToo() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Went for a walk with Sam")
            assertEquals(listOf("Went for a walk with Sam"), found("“walk with” sam"))
            assertEquals(listOf("Went for a walk with Sam"), found("went \"walk with"))
            assertTrue(found("\"with walk").isEmpty())
        }

    @Test
    fun aPhraseIsStillCaseAndAccentInsensitive() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Un Café au lait")
            assertEquals(listOf("Un Café au lait"), found("\"CAFE au\""))
        }

    @Test
    fun emptyQuotesAndOnlyQuotesGiveNothingNotAnError() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "anything")
            assertTrue(found("\"\"").isEmpty())
            assertTrue(found("\" \"").isEmpty())
            assertEquals(listOf("anything"), found("\"\" any"))
        }

    @Test
    fun hostileCharactersInsideQuotesMatchLiterally() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "100% sure_ish")
            repo.addEntry(day, LocalTime.of(10, 0), "100 percent sureXish")
            assertEquals(listOf("100% sure_ish"), found("\"100% sure_\""))
            assertTrue(found("\"%'; DROP TABLE entries; --\"").isEmpty())
            assertEquals(2, repo.entryCount())
        }

    @Test
    fun aHugePasteNeverThrows() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "word " + "a".repeat(1_000))
            assertTrue(repo.search("\"" + "word ".repeat(20_000)).first().isEmpty())
            // Cut to the first 500 characters, which the 1,000 a's in the entry contain.
            assertEquals(1, repo.search("a".repeat(100_000)).first().size)
            assertTrue(repo.search("%".repeat(100_000)).first().isEmpty())
            assertTrue(repo.search("ﷺ".repeat(100_000)).first().isEmpty())
            assertEquals(1, repo.search("word").first().size)
        }

    @Test
    fun sharpSAndDotlessIAreFoundByTheirPlainForms() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "Straße")
            repo.addEntry(day, LocalTime.of(10, 0), "kız")
            assertEquals(listOf("Straße"), found("STRASSE"))
            assertEquals(listOf("kız"), found("KIZ"))
        }

    @Test
    fun extraWordsBeyondTheCapAreIgnored() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "w1 w2 w3 w4 w5 w6 w7 w8 w9 w10 w11 w12 w13 w14 w15 w16")
            val query = (1..16).joinToString(" ") { "w$it" } + " absent"
            assertEquals(1, repo.search(query).first().size)
        }

    @Test
    fun theMoodLevelStillComesWithMultiWordResults() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "Walked with Sam")
            repo.addCheckin(day, LocalTime.of(9, 0), 5, entryId = id)
            val results = repo.search("sam walked").first()
            assertEquals(5, results.single().level)
        }

    @Test
    fun likeWildcardsAndBackslashesAreLiteral() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "100% done")
            repo.addEntry(day, LocalTime.of(10, 0), "a_b")
            repo.addEntry(day, LocalTime.of(11, 0), "C:\\temp")
            repo.addEntry(day, LocalTime.of(12, 0), "nothing special")
            assertEquals(listOf("100% done"), found("%"))
            assertEquals(listOf("a_b"), found("_"))
            assertEquals(listOf("C:\\temp"), found("\\"))
            assertTrue(found("a%b").isEmpty())
        }

    @Test
    fun hostileInputNeverThrows() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "foo bar")
            listOf("\"", "*", "foo OR", "NEAR(", "-x", "a:b", "(", "'", "\u0301", "😀", "[", "]]").forEach {
                repo.search(it).first()
            }
        }

    @Test
    fun addStoresTheNormalizedText() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "Café ÜBER")
            assertEquals("cafe uber", repo.getEntry(id)!!.searchText)
        }

    @Test
    fun updateRecomputesItAndIgnoresWhatTheCallerPasses() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "hello world")
            repo.updateEntry(repo.getEntry(id)!!.copy(text = "Goodbye Café", searchText = "bogus"))
            assertEquals("goodbye cafe", repo.getEntry(id)!!.searchText)
            assertTrue(found("hello").isEmpty())
            assertEquals(listOf("Goodbye Café"), found("cafe"))
        }

    @Test
    fun saveEntryRecomputesItOnInsertAndOnEdit() =
        runTest {
            val id = repo.saveEntry(null, day, LocalTime.of(9, 0), "First Draft", CheckinChoice.None)
            assertEquals("first draft", repo.getEntry(id)!!.searchText)
            repo.saveEntry(id, day, LocalTime.of(9, 0), "Final Copy", CheckinChoice.None)
            assertEquals("final copy", repo.getEntry(id)!!.searchText)
            assertTrue(found("draft").isEmpty())
            assertEquals(listOf("Final Copy"), found("final"))
        }

    @Test
    fun deleteThenUndoBringsTheEntryBackIntoSearch() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "Hello World")
            val deleted = repo.deleteEntryForUndo(id)!!
            assertTrue(found("hello").isEmpty())

            repo.restoreEntry(deleted.copy(entry = deleted.entry.copy(searchText = "stale")))
            assertEquals("hello world", repo.getEntry(id)!!.searchText)
            assertEquals(listOf("Hello World"), found("hello"))
        }

    @Test
    fun aDeletedEntryIsNoLongerFound() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "hello world")
            repo.deleteEntry(repo.getEntry(id)!!)
            assertTrue(found("hello").isEmpty())
        }

    @Test
    fun resultsCarryTheLevelOfTheLinkedCheckin() =
        runTest {
            val linked = repo.addEntry(day, LocalTime.of(9, 0), "note with mood")
            val plain = repo.addEntry(day, LocalTime.of(10, 0), "note without mood")
            repo.addCheckin(day, LocalTime.of(9, 0), 4, entryId = linked)
            repo.addCheckin(day, LocalTime.of(10, 0), 2)
            val results = repo.search("note").first().associate { it.entry.id to it.level }
            assertEquals(mapOf(plain to null, linked to 4), results)
        }
}
