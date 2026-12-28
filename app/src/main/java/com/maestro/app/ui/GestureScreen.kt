package com.maestro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maestro.app.AmadeusViewModel
import com.maestro.app.R
import com.maestro.app.camera.FaceCameraEffect
import com.maestro.app.data.GestureStyle
import com.maestro.app.data.Settings
import com.maestro.app.gesture.Turn
import com.maestro.app.ui.theme.Gold
import com.maestro.app.ui.theme.Parchment
import com.maestro.app.ui.theme.Wine
import kotlinx.coroutines.delay

private val GestureStyle.title: Int
    get() = when (this) {
        GestureStyle.HEAD -> R.string.head
        GestureStyle.MOUTH -> R.string.mouth
        GestureStyle.WINK -> R.string.wink
        GestureStyle.BLINK -> R.string.blinks
    }

private val GestureStyle.about: Int
    get() = when (this) {
        GestureStyle.HEAD -> R.string.head_about
        GestureStyle.MOUTH -> R.string.mouth_about
        GestureStyle.WINK -> R.string.wink_about
        GestureStyle.BLINK -> R.string.blinks_about
    }

private val GestureStyle.tryIt: Int
    get() = when (this) {
        GestureStyle.HEAD -> R.string.head_try
        GestureStyle.MOUTH -> R.string.mouth_try
        GestureStyle.WINK -> R.string.wink_try
        GestureStyle.BLINK -> R.string.blinks_try
    }

/** Choosing a gesture and trying it, with the camera on and no page to lose. */
@Composable
fun GestureScreen(model: AmadeusViewModel, camera: CameraPermission) {
    val settings by model.settings.collectAsStateWithLifecycle()
    BackHandler(onBack = model::leaveGestures)
    KeepScreenOn()
    if (camera.granted) {
        LaunchedEffect(Unit) { model.cameraStarted() }
        FaceCameraEffect(onFace = model::onFace, onUnavailable = model::cameraUnavailable)
    } else {
        LaunchedEffect(Unit) { camera.askOnce() }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (maxWidth > maxHeight * 1.15f) {
            Row {
                Mirror(model, settings, camera, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f)) {
                    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Wine))
                    Choices(settings, model::change, Modifier.fillMaxSize())
                }
            }
        } else {
            val mirrorHeight = maxOf(maxHeight * 0.42f, 330.dp)
            Column {
                Mirror(model, settings, camera, Modifier.fillMaxWidth().height(mirrorHeight))
                Choices(settings, model::change, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

/** The fermata at full size, following the player. */
@Composable
private fun Mirror(model: AmadeusViewModel, settings: Settings, camera: CameraPermission, modifier: Modifier) {
    val cameraFailed by model.cameraFailed.collectAsStateWithLifecycle()
    val tried by model.tried.collectAsStateWithLifecycle()
    LaunchedEffect(tried) {
        if (tried != null) {
            delay(1400)
            model.clearTried()
        }
    }
    Column(modifier.background(Wine).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(model::leaveGestures) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Parchment) }
            Text(stringResource(R.string.gestures), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge, color = Parchment)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LiveFermata(
                model.gesture.collectAsState(),
                FermataColors(arc = Parchment.copy(alpha = 0.3f), filled = Parchment, dot = Gold),
                Modifier.weight(1f, fill = false).widthIn(max = 380.dp).fillMaxWidth(0.6f)
            )
            Spacer(Modifier.height(20.dp))
            val headline = when (tried) {
                Turn.NEXT -> stringResource(R.string.next_page)
                Turn.BACK -> stringResource(R.string.go_back)
                null -> stringResource(settings.style.tryIt)
            }
            Text(
                headline, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.headlineSmall, color = if (tried == null) Parchment else Gold, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            // Gestures can be tried here even while they are off for reading.
            Text(
                gestureStatus(model, settings.copy(gesturesOn = true), camera, cameraFailed),
                style = MaterialTheme.typography.bodyMedium, color = Parchment.copy(alpha = 0.78f), textAlign = TextAlign.Center
            )
            if (!camera.granted) {
                Spacer(Modifier.height(16.dp))
                GoldButton(stringResource(if (camera.refused) R.string.open_settings else R.string.allow_camera), camera.ask)
            }
        }
    }
}

@Composable
private fun Choices(settings: Settings, change: ((Settings) -> Settings) -> Unit, modifier: Modifier) {
    Box(modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).navigationBarsPadding().padding(vertical = 20.dp)) {
            Text(
                stringResource(R.string.turn_with), Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground
            )
            Column(Modifier.selectableGroup()) {
                for (style in GestureStyle.entries) {
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(settings.style == style, role = Role.RadioButton) { change { it.copy(style = style) } }
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RadioButton(settings.style == style, onClick = null, Modifier.padding(top = 2.dp))
                        Column {
                            Text(stringResource(style.title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                            Text(stringResource(style.about), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Column(Modifier.padding(horizontal = 24.dp)) {
                SwitchRow(stringResource(R.string.swap), null, settings.swapped) { on -> change { it.copy(swapped = on) } }
                if (settings.style != GestureStyle.BLINK) {
                    val name = stringResource(R.string.sensitivity)
                    Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                    Slider(
                        settings.sensitivity, { value -> change { it.copy(sensitivity = value) } },
                        steps = 3, modifier = Modifier.semantics { contentDescription = name }
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.less_sensitive), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.more_sensitive), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
