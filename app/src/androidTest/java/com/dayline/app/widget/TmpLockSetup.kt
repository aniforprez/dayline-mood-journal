package com.dayline.app.widget

import androidx.test.core.app.ApplicationProvider
import com.dayline.app.DaylineApp
import kotlinx.coroutines.runBlocking
import org.junit.Test

// Throwaway for screenshots; deleted before the commit.
class TmpLockSetup {
    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services

    @Test
    fun lockOn() {
        runBlocking { services.settingsStore.setLockEnabled(true) }
        Thread.sleep(6000)
    }

    @Test
    fun lockOff() {
        runBlocking { services.settingsStore.setLockEnabled(false) }
        Thread.sleep(6000)
    }
}
