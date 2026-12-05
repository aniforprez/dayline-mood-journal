package com.dayline.app.ui.onboarding

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OnboardingViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var store: SettingsStore
    private lateinit var viewModel: OnboardingViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        store = SettingsStore(createSettingsDataStore(File(folder.root, "s.preferences_pb"), scope))
        viewModel = OnboardingViewModel(repo, store)
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private suspend fun onboardingDone() = store.settings().first().onboardingDone

    @Test
    fun firstRunWithNoDataShowsOnboarding() =
        runBlocking {
            assertTrue(viewModel.shouldImport())
            assertFalse("only finish() marks it done", onboardingDone())
        }

    @Test
    fun existingDataSkipsOnboardingAndMarksItDoneSoItNeverReturns() =
        runBlocking {
            repo.addCheckin(LocalDate.of(2026, 11, 20), LocalTime.of(9, 0), 4)
            assertFalse(viewModel.shouldImport())
            assertTrue(onboardingDone())
        }

    @Test
    fun deletingEverythingLaterDoesNotBringOnboardingBack() =
        runBlocking {
            val id = repo.addCheckin(LocalDate.of(2026, 11, 20), LocalTime.of(9, 0), 4)
            assertFalse(viewModel.shouldImport())
            repo.deleteCheckinById(id)
            assertTrue(repo.isEmpty())
            assertFalse(viewModel.shouldImport())
        }

    @Test
    fun finishStillWritesWhenTheViewModelIsClearedAtOnce() =
        runBlocking {
            // Leaving onboarding pops its back stack entry, which clears the view model in the same frame.
            viewModel.finish()
            viewModel.viewModelScope.cancel()
            withTimeout(5.seconds) { store.settings().first { it.onboardingDone } }
            assertTrue(onboardingDone())
        }

    @Test
    fun finishMarksOnboardingDone() =
        runBlocking {
            assertTrue(viewModel.shouldImport())
            viewModel.finish()
            withTimeout(5.seconds) { store.settings().first { it.onboardingDone } }
            assertTrue(onboardingDone())
            assertFalse(viewModel.shouldImport())
        }
}
