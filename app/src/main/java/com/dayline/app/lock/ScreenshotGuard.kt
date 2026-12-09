package com.dayline.app.lock

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Whenever the lock is on (not only while locked), keeps this activity's window out of screenshots, screen recordings
 * and Recents thumbnails, so that journal text shown after an unlock is never captured.
 */
fun ComponentActivity.keepOutOfScreenshotsWhileTheLockIsOn(lock: LockViewModel) {
    lifecycleScope.launch {
        lock.state.collect {
            if (it?.enabled == true) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else if (it != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
