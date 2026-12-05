package com.dayline.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.backup.BackupFiles
import com.dayline.app.data.backup.ImportResult
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val main = MainDispatcherRule(dispatcher)

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var files: FakeFiles
    private val uri: Uri = Uri.parse("content://test/backup.json")
    private val seen = mutableListOf<ImportState>()
    private var watcher: Job? = null

    private class FakeFiles : BackupFiles {
        var content: String = ""
        var readFails = false
        var writeFails = false
        var failure: Exception? = null // Anything a file provider might throw.
        var written: String? = null

        override suspend fun read(uri: Uri): String {
            failure?.let { throw it }
            return if (readFails) throw IOException("gone") else content
        }

        override suspend fun write(
            uri: Uri,
            text: String,
        ) {
            failure?.let { throw it }
            if (writeFails) throw IOException("full")
            written = text
        }
    }

    private val sample: String
        get() = checkNotNull(javaClass.classLoader?.getResource("backup-v1-sample.json")).readText()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        files = FakeFiles()
    }

    @After
    fun tearDown() {
        watcher?.cancel()
        main.stopViewModels()
        db.close()
    }

    private fun viewModel(): ImportViewModel {
        val vm = main.track(ImportViewModel(repo, files, dispatcher))
        watcher = CoroutineScope(Dispatchers.Unconfined).launch { vm.state.collect { seen += it } }
        return vm
    }

    private suspend fun ImportViewModel.nextEvent(): BackupEvent = withTimeout(10.seconds) { events.first() }

    /** The dry run and the import go through Room's own executor, so they finish a moment after the call. */
    private suspend fun ImportViewModel.settled(): ImportState =
        withTimeout(10.seconds) { state.first { it != ImportState.Reading && it != ImportState.Importing } }

    @Test
    fun aGoodFileLeadsToConfirmThenImportingThenDone() =
        runBlocking {
            files.content = sample
            val vm = viewModel()

            vm.startImport(uri)

            val counts = ImportResult(entries = 2, checkins = 2, dayMoods = 1, duplicates = 0, skipped = 0)
            assertEquals(ImportState.Confirm(counts), vm.settled())
            assertEquals(0, repo.entryCount()) // Nothing is written before the user confirms.

            vm.confirm()

            assertEquals(BackupEvent.Imported(counts), vm.nextEvent())
            assertEquals(listOf(ImportState.Idle, ImportState.Reading, ImportState.Confirm(counts)), seen.take(3))
            assertTrue(seen.contains(ImportState.Importing))
            assertEquals(ImportState.Idle, vm.settled())
            assertEquals(2, repo.entryCount())
            assertEquals(2, repo.checkinCount())
        }

    @Test
    fun cancellingAtTheConfirmWritesNothing() =
        runBlocking {
            files.content = sample
            val vm = viewModel()
            vm.startImport(uri)
            vm.settled()

            vm.dismiss()
            vm.confirm() // Nothing is pending any more.

            assertEquals(ImportState.Idle, vm.state.value)
            assertEquals(0, repo.entryCount())
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun aFileThatIsAlreadyHereSaysSoInItsCounts() =
        runBlocking {
            files.content = sample
            val vm = viewModel()
            vm.startImport(uri)
            vm.settled()
            vm.confirm()
            vm.nextEvent()

            vm.startImport(uri)

            val counts = ImportResult(entries = 0, checkins = 0, dayMoods = 0, duplicates = 5, skipped = 0)
            assertEquals(ImportState.Confirm(counts), vm.settled())
        }

    @Test
    fun malformedJsonBecomesTheNotABackupError() =
        runBlocking {
            files.content = "{ this is not json"
            val vm = viewModel()

            vm.startImport(uri)

            assertEquals(ImportState.Failed(ImportError.NOT_A_BACKUP), vm.state.value)
            vm.dismiss()
            assertEquals(ImportState.Idle, vm.state.value)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun aNewerVersionBecomesTheUpdateTheAppError() =
        runBlocking {
            files.content = """{"version":2,"entries":[{"id":1,"date":"2026-11-20","time":"09:00","text":"x"}]}"""
            val vm = viewModel()

            vm.startImport(uri)

            assertEquals(ImportState.Failed(ImportError.NEWER_VERSION), vm.state.value)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun aFileThatCannotBeReadBecomesTheCouldntReadError() =
        runBlocking {
            files.readFails = true
            val vm = viewModel()

            vm.startImport(uri)

            assertEquals(ImportState.Failed(ImportError.UNREADABLE), vm.state.value)
        }

    @Test
    fun whateverAFileProviderThrowsOnReadBecomesAMessage() =
        runBlocking {
            listOf(IllegalArgumentException("bad uri"), IllegalStateException("provider died")).forEach {
                files.failure = it
                val vm = viewModel()

                vm.startImport(uri)

                assertEquals(ImportState.Failed(ImportError.UNREADABLE), vm.settled())
            }
        }

    @Test
    fun whateverAFileProviderThrowsOnWriteBecomesAMessage() =
        runBlocking {
            listOf(IllegalArgumentException("bad uri"), IllegalStateException("provider died")).forEach {
                files.failure = it
                val vm = viewModel()

                vm.export(uri)

                assertEquals(BackupEvent.ExportFailed, vm.nextEvent())
            }
        }

    @Test
    fun readingShowsUntilTheDryRunIsDoneAndImportingUntilTheWriteIs() =
        runBlocking {
            files.content = sample
            val vm = viewModel()
            vm.startImport(uri)
            vm.settled()
            vm.confirm()
            vm.nextEvent()

            val kinds = seen.map { it::class.simpleName }
            assertEquals(listOf("Idle", "Reading", "Confirm", "Importing", "Idle"), kinds)
        }

    @Test
    fun aFailureDuringTheRealImportBecomesAMessageAndWritesNothing() =
        runBlocking {
            files.content = sample
            val vm = viewModel()
            vm.startImport(uri)
            vm.settled()
            // The dry run passed; now the write hits a database error, after the entries are in.
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER boom BEFORE INSERT ON mood_checkins BEGIN SELECT RAISE(ABORT, 'boom'); END",
            )

            vm.confirm()

            assertEquals(ImportState.Failed(ImportError.IMPORT_FAILED), vm.settled())
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun exportWritesTheJsonAndReportsHowManyEntries() =
        runBlocking {
            repo.addEntry(LocalDate.of(2026, 11, 20), LocalTime.of(9, 0), "one")
            repo.addEntry(LocalDate.of(2026, 11, 21), LocalTime.of(9, 0), "two")
            val vm = viewModel()

            vm.export(uri)

            assertEquals(BackupEvent.Exported(2), vm.nextEvent())
            val written = checkNotNull(files.written)
            assertTrue(written.contains("\"version\":1"))
            assertTrue(written.contains("\"text\":\"two\""))
        }

    @Test
    fun aFailedExportReportsItWithoutCrashing() =
        runBlocking {
            files.writeFails = true
            val vm = viewModel()

            vm.export(uri)

            assertEquals(BackupEvent.ExportFailed, vm.nextEvent())
        }
}
