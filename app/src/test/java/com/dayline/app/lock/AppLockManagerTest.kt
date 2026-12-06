package com.dayline.app.lock

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.settings.RelockAfter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock the test moves by hand. */
private class TestClock(
    var now: Instant = Instant.parse("2026-12-06T09:00:00Z"),
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now

    fun advance(duration: Duration) {
        now = now.plus(duration)
    }
}

/** A device credential that answers [result] and records each prompt, which the test completes by hand. */
private class FakeCredential(
    var result: Int = BiometricManager.BIOMETRIC_SUCCESS,
    var secure: Boolean = true,
) : DeviceCredential {
    val prompted = mutableListOf<Int>()
    private var pending: (() -> Unit)? = null

    override fun isDeviceSecure(context: Context): Boolean = secure

    override fun canAuthenticate(
        context: Context,
        authenticators: Int,
    ): Int = result

    override fun authenticate(
        activity: FragmentActivity,
        authenticators: Int,
        onSuccess: () -> Unit,
    ) {
        prompted += authenticators
        pending = onSuccess
    }

    fun succeed() = checkNotNull(pending).invoke()
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppLockManagerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(UnconfinedTestDispatcher())
    private val settings = MutableStateFlow(AppSettings(lockEnabled = true))
    private val clock = TestClock()
    private val credential = FakeCredential()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun manager(sdkInt: Int = 37) = AppLockManager(settings, clock, scope, sdkInt, credential)

    private fun AppLockManager.unlockNow() {
        unlock(Robolectric.buildActivity(FragmentActivity::class.java).setup().get())
        this@AppLockManagerTest.credential.succeed()
    }

    private fun relockAfter(value: RelockAfter) {
        settings.value = settings.value.copy(relockAfter = value)
    }

    /** Leaves the app for [away] and comes back. */
    private fun AppLockManager.leaveFor(away: Duration) {
        onBackground()
        clock.advance(away)
        onForeground()
    }

    @Test
    fun aColdStartIsLockedWhenTheLockIsOn() {
        assertTrue(manager().isLocked().value)
    }

    @Test
    fun aColdStartIsOpenWhenTheLockIsOff() {
        settings.value = AppSettings(lockEnabled = false)
        assertFalse(manager().isLocked().value)
    }

    @Test
    fun unlockingAsksForTheDeviceCredentialAndOpens() {
        val lock = manager()
        lock.unlock(Robolectric.buildActivity(FragmentActivity::class.java).setup().get())
        assertTrue("locked until the prompt succeeds", lock.isLocked().value)
        credential.succeed()
        assertFalse(lock.isLocked().value)
        assertEquals(1, credential.prompted.size)
        assertTrue(credential.prompted.single() and DEVICE_CREDENTIAL != 0)
    }

    @Test
    fun belowApi30TheAuthenticatorsAreWeakBiometricsOrTheDeviceCredential() {
        val lock = manager(sdkInt = 29)
        lock.unlockNow()
        lock.canEnable(context)
        assertEquals(listOf(BIOMETRIC_WEAK or DEVICE_CREDENTIAL), credential.prompted)
    }

    @Test
    fun fromApi30TheAuthenticatorsAreStrongBiometricsOrTheDeviceCredential() {
        val lock = manager(sdkInt = 30)
        lock.unlockNow()
        lock.canEnable(context)
        assertEquals(listOf(BIOMETRIC_STRONG or DEVICE_CREDENTIAL), credential.prompted)
    }

    @Test
    @Config(sdk = [29])
    fun thePromptForApi29BuildsWithItsAuthenticators() {
        // Strong biometrics with the device credential is not a supported combination on API 28-29.
        promptInfo("Unlock", authenticatorsFor(29))
    }

    @Test
    @Config(sdk = [30])
    fun thePromptForApi30BuildsWithItsAuthenticators() {
        promptInfo("Unlock", authenticatorsFor(30))
    }

    @Test
    fun turningTheLockOnDoesNotLockOrPrompt() {
        settings.value = AppSettings(lockEnabled = false)
        val lock = manager()
        settings.value = AppSettings(lockEnabled = true)
        assertFalse(lock.isLocked().value)
        assertTrue(credential.prompted.isEmpty())
    }

    @Test
    fun turningTheLockOffOpensIt() {
        val lock = manager()
        settings.value = AppSettings(lockEnabled = false)
        assertFalse(lock.isLocked().value)
    }

    @Test
    fun fiveMinutesLocksAfterFiveMinutesAwayAndNotBefore() {
        relockAfter(RelockAfter.FIVE_MINUTES)
        val lock = manager()
        lock.unlockNow()
        lock.leaveFor(Duration.ofMinutes(4).plusSeconds(59))
        assertFalse(lock.isLocked().value)
        lock.leaveFor(Duration.ofMinutes(5))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun fifteenMinutesLocksAfterFifteenMinutesAway() {
        relockAfter(RelockAfter.FIFTEEN_MINUTES)
        val lock = manager()
        lock.unlockNow()
        lock.leaveFor(Duration.ofMinutes(14).plusSeconds(59))
        assertFalse(lock.isLocked().value)
        lock.leaveFor(Duration.ofMinutes(15))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun immediatelyLocksOnAnyReturn() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        lock.leaveFor(Duration.ZERO)
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun appRestartStaysOpenAfterAnHourAwayButANewProcessIsLocked() {
        relockAfter(RelockAfter.APP_RESTART)
        val lock = manager()
        lock.unlockNow()
        lock.leaveFor(Duration.ofHours(1))
        assertFalse(lock.isLocked().value)
        assertTrue("a new process", manager().isLocked().value)
    }

    @Test
    fun aChangedPeriodAppliesToTheNextTimeAway() {
        relockAfter(RelockAfter.FIFTEEN_MINUTES)
        val lock = manager()
        lock.unlockNow()
        lock.leaveFor(Duration.ofMinutes(1))
        assertFalse(lock.isLocked().value)
        relockAfter(RelockAfter.IMMEDIATELY)
        lock.leaveFor(Duration.ofSeconds(1))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun comingBackFromThePickerTheAppOpenedDoesNotLockButOnlyOnce() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        lock.expectExternalActivity()
        lock.leaveFor(Duration.ofMinutes(2))
        assertFalse("back from the picker", lock.isLocked().value)
        lock.leaveFor(Duration.ofSeconds(1))
        assertTrue("the next time away", lock.isLocked().value)
    }

    @Test
    fun anExemptionNotFollowedByLeavingDoesNotCoverALaterAbsence() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        // The picker closed before the app counted as gone, or it never opened.
        lock.expectExternalActivity()
        clock.advance(Duration.ofHours(2))
        lock.leaveFor(Duration.ofSeconds(1))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun anExemptionEndsWhenTheAppIsBackOnScreen() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        lock.expectExternalActivity()
        lock.onResumed()
        lock.leaveFor(Duration.ofSeconds(1))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun aPickerThatCannotOpenLeavesNoExemptionBehind() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        launchExternal(lock) { throw ActivityNotFoundException("no picker") }
        lock.leaveFor(Duration.ofSeconds(1))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun anAbsenceLongerThanThePickerAllowanceLocks() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        lock.expectExternalActivity()
        lock.leaveFor(Duration.ofMinutes(10).plusSeconds(1))
        assertTrue(lock.isLocked().value)
    }

    @Test
    fun aPickerReturnWithinTheAllowanceStaysOpen() {
        relockAfter(RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.unlockNow()
        lock.expectExternalActivity()
        clock.advance(Duration.ofSeconds(2))
        lock.leaveFor(Duration.ofMinutes(10))
        assertFalse(lock.isLocked().value)
    }

    @Test
    fun withTheLockOffComingBackNeverLocks() {
        settings.value = AppSettings(lockEnabled = false, relockAfter = RelockAfter.IMMEDIATELY)
        val lock = manager()
        lock.leaveFor(Duration.ofHours(1))
        assertFalse(lock.isLocked().value)
    }

    @Test
    fun theLockCanBeTurnedOnOnlyWithAScreenLock() {
        val lock = manager()
        assertTrue(lock.canEnable(context))
        credential.secure = false
        credential.result = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        assertFalse(lock.canEnable(context))
    }

    @Test
    fun anOddBiometricStateDoesNotStopTheLockFromBeingTurnedOnWhenThePhoneHasAScreenLock() {
        val lock = manager()
        oddResults.forEach {
            credential.result = it
            assertTrue("canEnable with $it", lock.canEnable(context))
        }
    }

    @Test
    fun anOddBiometricStateKeepsAColdStartLocked() {
        oddResults.forEach {
            credential.result = it
            val lock = manager()
            assertTrue("locked with $it", lock.isLocked().value)
            assertTrue("a phone with a screen lock is never inactive ($it)", lock.canEnable(context))
        }
    }

    @Test
    fun withNoScreenLockTheLockCannotBeEnabledWhateverTheBiometricsSay() {
        credential.secure = false
        val lock = manager()
        listOf(BiometricManager.BIOMETRIC_SUCCESS, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE).forEach {
            credential.result = it
            assertFalse(lock.canEnable(context))
        }
    }

    private val oddResults =
        listOf(
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
        )
}
