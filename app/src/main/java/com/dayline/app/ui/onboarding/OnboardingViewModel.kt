package com.dayline.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.ui.settings.SettingsStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First-run onboarding: whether to show it, and the end of it. */
class OnboardingViewModel(
    private val repository: JournalRepository,
    private val store: SettingsStore,
) : ViewModel() {
    /**
     * True on a first run: nothing is done yet and the journal is empty. A journal with data (an update, or a
     * restored backup) never sees onboarding, and is marked done here so that deleting everything later does not
     * bring it back.
     */
    suspend fun shouldImport(): Boolean {
        val firstRun = !store.settings().first().onboardingDone && repository.isEmpty()
        if (!firstRun) store.setOnboardingDone()
        return firstRun
    }

    /**
     * Onboarding is over, by importing a backup or starting fresh. The screen leaves for Home at once, which clears
     * this view model, so the write must not be cancelled with it.
     */
    fun finish() {
        viewModelScope.launch { withContext(NonCancellable) { store.setOnboardingDone() } }
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            store: SettingsStore,
        ) = viewModelFactory { initializer { OnboardingViewModel(repository, store) } }
    }
}
