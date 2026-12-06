package com.dayline.app.lock

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.atomic.AtomicReference

/**
 * Stands in for the system's credential prompt, so that the tests do not depend on its UI: [succeed] answers the
 * prompt the app last asked for, and [result] is what the phone says about its screen lock.
 */
class FakeDeviceCredential(
    @Volatile var result: Int = BiometricManager.BIOMETRIC_SUCCESS,
    @Volatile var secure: Boolean = true,
) : DeviceCredential {
    override fun isDeviceSecure(context: Context): Boolean = secure

    private val pending = AtomicReference<(() -> Unit)?>(null)

    val prompted: Boolean get() = pending.get() != null

    override fun canAuthenticate(
        context: Context,
        authenticators: Int,
    ): Int = result

    override fun authenticate(
        activity: FragmentActivity,
        authenticators: Int,
        onSuccess: () -> Unit,
    ) {
        pending.set(onSuccess)
    }

    fun succeed() {
        checkNotNull(pending.getAndSet(null)) { "no prompt to answer" }.invoke()
    }
}
