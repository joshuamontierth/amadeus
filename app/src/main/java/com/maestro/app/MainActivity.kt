package com.maestro.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maestro.app.gesture.Turn
import com.maestro.app.ui.GestureScreen
import com.maestro.app.ui.LibraryScreen
import com.maestro.app.ui.ReaderScreen
import com.maestro.app.ui.rememberCameraPermission
import com.maestro.app.ui.theme.AmadeusTheme

class MainActivity : ComponentActivity() {
    private val model: AmadeusViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every screen has wine behind the status bar.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) addFrom(intent)
        setContent { AmadeusTheme { Amadeus(model) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        addFrom(intent)
    }

    /** Page-turning pedals present themselves as keyboards, and most send one of these. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val turn = when (event.keyCode) {
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_SPACE -> Turn.NEXT
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> Turn.BACK
            else -> null
        }
        if (turn == null || model.screen.value != Screen.READER) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) model.turn(turn)
        return true
    }

    /** PDFs opened with or shared to the app. */
    private fun addFrom(intent: Intent) {
        val uris = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        model.add(uris)
    }
}

@Composable
private fun Amadeus(model: AmadeusViewModel) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val camera = rememberCameraPermission()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(Unit) {
        model.messages.collect { message ->
            snackbar.showSnackbar(
                resources.getString(
                    when (message) {
                        AmadeusViewModel.Message.CANT_OPEN -> R.string.cant_open
                        AmadeusViewModel.Message.CANT_ADD_SOME -> R.string.cant_add_some
                    }
                )
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        Crossfade(screen, animationSpec = tween(180), label = "screen") { shown ->
            when (shown) {
                Screen.LIBRARY -> LibraryScreen(model)
                Screen.READER -> ReaderScreen(model, camera)
                Screen.GESTURES -> GestureScreen(model, camera)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}
