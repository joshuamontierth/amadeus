package com.maestro.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * @property refused Android no longer shows its question, so [ask] leads to the app's page in Android's settings
 * @property askOnce asks unless the player has already been asked since opening the app
 */
class CameraPermission(val granted: Boolean, val refused: Boolean, val ask: () -> Unit, val askOnce: () -> Unit)

@Composable
fun rememberCameraPermission(): CameraPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun check() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(check()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        granted = yes
        refused = !yes && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }
    // It may have been changed in Android's settings in the meantime.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = check() }

    val ask = {
        asked = true
        if (refused) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        } else {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }
    return CameraPermission(granted, refused, ask, askOnce = { if (!asked) ask() })
}

@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Hides Android's status and navigation bars while [hidden]. */
@Composable
fun HideSystemBars(hidden: Boolean) {
    val bars = systemBars() ?: return
    DisposableEffect(hidden) {
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun systemBars(): WindowInsetsControllerCompat? {
    val view = LocalView.current
    val activity: Activity = LocalActivity.current ?: return null
    return remember(activity, view) { WindowCompat.getInsetsController(activity.window, view) }
}
