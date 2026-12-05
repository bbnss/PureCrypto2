package com.bbnss.purecrypto2.ui.common

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bbnss.purecrypto2.notify.Notifier
import com.bbnss.purecrypto2.work.BackgroundWork

/**
 * Notification permission and state, kept at the top of the UI so a request started on one screen
 * survives navigating away. Re-checked whenever the app comes back to the foreground.
 */
@Stable
class NotificationAccess internal constructor(private val context: Context) {
    // Bumped on every re-check, so readers of allowed() recompose.
    private var version by mutableIntStateOf(0)
    internal var launcher: ActivityResultLauncher<String>? = null
    private var settingsIfDenied = false

    fun allowed(channel: String? = null): Boolean {
        version
        return Notifier.canNotify(context, channel)
    }

    internal fun refresh() {
        version++
    }

    internal fun onResult(granted: Boolean) {
        refresh()
        // Alerts already true were held back while notifications were off: check them now.
        if (granted) BackgroundWork.checkAlertsNow(context)
        if (!granted && settingsIfDenied) openSettings()
        settingsIfDenied = false
    }

    /** Asks for the permission when Android requires it. Android itself stops asking after two refusals. */
    fun request() {
        if (Notifier.needsPermission(context)) launcher?.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** The user explicitly wants notifications: ask, or open the system settings if Android won't. */
    fun turnOn() {
        if (Notifier.needsPermission(context) && launcher != null) {
            settingsIfDenied = true
            launcher?.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openSettings()
        }
    }

    fun openSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }
        context.startSafely(intent)
    }
}

val LocalNotificationAccess = staticCompositionLocalOf<NotificationAccess> { error("NotificationAccess not provided") }

@Composable
fun rememberNotificationAccess(): NotificationAccess {
    val context = LocalContext.current
    val access = remember(context) { NotificationAccess(context) }
    access.launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), access::onResult)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access.refresh() }
    return access
}

/** The system list where the user can exempt apps from battery optimisation. */
fun Context.openBatterySettings() {
    startSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

private fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Some vendor builds remove these screens: nothing better to offer.
    }
}
