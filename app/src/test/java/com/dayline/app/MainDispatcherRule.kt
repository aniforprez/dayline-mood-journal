package com.dayline.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Sets `Dispatchers.Main` to [dispatcher] for one test and puts it back afterwards.
 *
 * `Dispatchers.setMain`/`resetMain` throw "Dispatchers.Main is used concurrently with setting it" if any other
 * thread reads `Dispatchers.Main` at that moment. A view model's coroutines read it every time one resumes onto
 * `viewModelScope` (a Room or DataStore flow answering from its own thread, a draft prune on IO), so work left
 * running from one test collides with the next test's `setMain` or its own `resetMain`. Pass every view model
 * the test builds through [track]: when the test ends this cancels each one's scope and waits for its work to
 * finish, and only then resets Main.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    private val tracked = CopyOnWriteArrayList<ViewModel>()

    /** Registers [viewModel] to be shut down at the end of the test, and returns it. */
    fun <T : ViewModel> track(viewModel: T): T {
        tracked += viewModel
        return viewModel
    }

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    /**
     * Cancels every tracked view model's scope and waits for its work to finish. A test that closes something the
     * view models read (its Room database) calls this first, in its `@After`: a flow still collecting from a closed
     * database throws an uncaught "Database is closed" that a later test then reports as its own failure. The rule
     * calls it again when the test ends, so a test that has nothing to close need not.
     */
    fun stopViewModels() {
        val jobs = tracked.map { it.viewModelScope.coroutineContext.job }
        tracked.clear()
        jobs.forEach { it.cancel() }
        // A coroutine on a test dispatcher only learns it was cancelled when the scheduler runs.
        dispatcher.scheduler.runCurrent()
        runBlocking { withTimeout(JOIN_TIMEOUT_MS) { jobs.forEach { it.cancelAndJoin() } } }
    }

    override fun finished(description: Description) {
        try {
            stopViewModels()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val JOIN_TIMEOUT_MS = 10_000L
    }
}
