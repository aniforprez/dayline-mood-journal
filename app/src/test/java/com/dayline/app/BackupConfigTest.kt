package com.dayline.app

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Before Android 12 only the allowBackup flag (not the XML rules) must keep data out of backup. */
@RunWith(RobolectricTestRunner::class)
class BackupConfigTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    @Config(sdk = [30])
    fun allowBackupResourceIsFalseOnApi30() {
        assertFalse(context.resources.getBoolean(R.bool.allow_backup))
    }

    @Test
    @Config(sdk = [31])
    fun allowBackupResourceIsTrueOnApi31() {
        assertTrue(context.resources.getBoolean(R.bool.allow_backup))
    }

    @Test
    @Config(sdk = [30])
    fun backupFlagIsOffOnApi30() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    @Config(sdk = [31])
    fun backupFlagIsOnOnApi31() {
        assertEquals(
            ApplicationInfo.FLAG_ALLOW_BACKUP,
            context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP,
        )
    }
}
