package com.dayline.app.lock

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.dayline.app.R
import com.dayline.app.ui.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** The phone's own screen lock, which the app lock asks for; tests put a stand-in in its place. */
interface DeviceCredential {
    /** A `BiometricManager.BIOMETRIC_*` result: whether [authenticators] can be used on this phone now. */
    fun canAuthenticate(
        context: Context,
        authenticators: Int,
    ): Int

    /** Whether the phone has a screen lock at all, whatever state its biometrics are in. */
    fun isDeviceSecure(context: Context): Boolean

    /** Shows the system prompt over [activity] and calls [onSuccess] once the user has passed it. */
    fun authenticate(
        activity: FragmentActivity,
        authenticators: Int,
        onSuccess: () -> Unit,
    )
}

/** The system's biometric and screen-lock prompt. The app has no PIN of its own. */
object SystemDeviceCredential : DeviceCredential {
    override fun canAuthenticate(
        context: Context,
        authenticators: Int,
    ): Int = BiometricManager.from(context).canAuthenticate(authenticators)

    override fun isDeviceSecure(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    override fun authenticate(
        activity: FragmentActivity,
        authenticators: Int,
        onSuccess: () -> Unit,
    ) {
        // The prompt is a fragment, which cannot be added once the activity has saved its state.
        if (activity.supportFragmentManager.isStateSaved) return
        // The callback only reports back to the lock, so it outlives a rotation of the activity safely.
        val callback =
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            }
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            .authenticate(promptInfo(activity.getString(R.string.lock_prompt_title), authenticators))
    }
}

/**
 * Biometrics or the screen lock. Strong biometrics with the device credential is not a supported pair on API 28-29,
 * so below API 30 it is weak biometrics with the device credential.
 */
internal fun authenticatorsFor(sdkInt: Int): Int =
    if (sdkInt >= Build.VERSION_CODES.R) {
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    } else {
        BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }

/** The prompt's settings. With the device credential allowed there is no cancel button of the app's own. */
internal fun promptInfo(
    title: String,
    authenticators: Int,
): BiometricPrompt.PromptInfo =
    BiometricPrompt.PromptInfo
        .Builder()
        .setTitle(title)
        .setAllowedAuthenticators(authenticators)
        .build()

/**
 * Opens a screen of the system's own with [launch] (a file picker, a settings page), so that coming back from it
 * does not lock. When nothing can open it, the expectation is dropped at once and nothing happens.
 */
fun launchExternal(
    lock: AppLockManager,
    launch: () -> Unit,
) {
    lock.expectExternalActivity()
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
        lock.onResumed()
    }
}

/** Time since the phone started, which, unlike the wall clock, the user cannot set back to dodge the lock. */
internal object ElapsedRealtimeClock : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = Instant.ofEpochMilli(SystemClock.elapsedRealtime())
}

/**
 * Whether the journal is locked. A new process starts locked when the lock is on; leaving the app for the
 * `relockAfter` period locks it again ([onBackground] and [onForeground] come from the whole process, so moving
 * between the app's own screens never counts). Turning the lock on never locks by itself, and turning it off opens.
 * The on/off setting lives in `SettingsStore` only and arrives through [settings].
 */
class AppLockManager(
    settings: Flow<AppSettings>,
    private val clock: Clock,
    scope: CoroutineScope,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    credential: DeviceCredential = SystemDeviceCredential,
) {
    /** The prompt in use; instrumented tests replace it so that they do not depend on the system's UI. */
    @VisibleForTesting
    internal var credential: DeviceCredential = credential

    // Locked until the settings say the lock is off, so nothing shows before they are read.
    private val locked = MutableStateFlow(true)

    @Volatile private var current: AppSettings? = null
    private var leftAt: Instant? = null
    private var expectedAt: Instant? = null
    private var absenceExpected = false

    init {
        scope.launch {
            settings.collect {
                current = it
                if (!it.lockEnabled) locked.value = false
            }
        }
    }

    fun isLocked(): StateFlow<Boolean> = locked.asStateFlow()

    /**
     * Whether this phone has a screen lock for the app lock to ask for. Only that decides it: a biometric state that
     * is odd right now (hardware busy, an update pending) must neither open a lock that is on nor stop one being set.
     */
    fun canEnable(context: Context): Boolean = credential.isDeviceSecure(context)

    /** Asks for the screen lock over [activity], and opens the journal once it is given. */
    fun unlock(activity: FragmentActivity) {
        if (!locked.value) return
        credential.authenticate(activity, authenticatorsFor(sdkInt)) { locked.value = false }
    }

    /** Every activity of the app has stopped. The absence is the expected one when it starts soon after the call. */
    fun onBackground() {
        val now = clock.instant()
        leftAt = now
        absenceExpected = expectedAt?.let { Duration.between(it, now) <= EXTERNAL_START_WINDOW } == true
        expectedAt = null
    }

    /** An activity of the app has started after all of them had stopped. */
    fun onForeground() {
        val left = leftAt ?: return
        val away = Duration.between(left, clock.instant())
        val exempt = absenceExpected && away <= EXTERNAL_RETURN_ALLOWANCE
        leftAt = null
        absenceExpected = false
        expectedAt = null
        val minutes = current?.takeIf { it.lockEnabled }?.relockAfter?.minutes
        if (!exempt && minutes != null && away >= Duration.ofMinutes(minutes.toLong())) locked.value = true
    }

    /**
     * Called right before the app opens a screen of the system's own (a file picker, a settings page), which stops
     * the app's activity: the return from it does not lock. Only that one return, only when the app leaves within
     * [EXTERNAL_START_WINDOW] of the call, and only when it is back within [EXTERNAL_RETURN_ALLOWANCE].
     */
    fun expectExternalActivity() {
        expectedAt = clock.instant()
    }

    /**
     * One of the app's screens is in front again: an expected screen that never opened, or closed before the app
     * counted as gone, no longer covers a later absence. Also called when that screen failed to open.
     */
    fun onResumed() {
        expectedAt = null
    }

    /** Locks as a new process would. Tests use it to start from a cold start's state. */
    @VisibleForTesting
    internal fun relock() {
        locked.value = true
    }

    companion object {
        /** The app counts as gone 0.7 s after its last activity stops; a picker opens well within this. */
        val EXTERNAL_START_WINDOW: Duration = Duration.ofSeconds(10)

        /** Long enough to find a file in a picker; a longer absence is treated as any other. */
        val EXTERNAL_RETURN_ALLOWANCE: Duration = Duration.ofMinutes(10)
    }
}
