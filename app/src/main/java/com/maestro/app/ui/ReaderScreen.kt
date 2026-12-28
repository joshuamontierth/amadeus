package com.maestro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maestro.app.AmadeusViewModel
import com.maestro.app.R
import com.maestro.app.Reading
import com.maestro.app.camera.FaceCameraEffect
import com.maestro.app.data.Paper
import com.maestro.app.data.Place
import com.maestro.app.data.Settings
import com.maestro.app.gesture.Status
import com.maestro.app.gesture.Turn
import com.maestro.app.ui.theme.Gold
import com.maestro.app.ui.theme.Parchment
import com.maestro.app.ui.theme.Wine
import kotlin.math.roundToInt

private val Settle = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** What the page is printed on, and in. */
private class Print(val paper: Color, val ink: Color) {
    /** Maps white to the paper and black to the ink. */
    val filter: ColorFilter? = if (paper == Color.White) null else {
        fun row(channel: Int, ink: Float, paper: Float) = FloatArray(5).also { it[channel] = paper - ink; it[4] = ink * 255f }
        val rows = row(0, ink.red, paper.red) + row(1, ink.green, paper.green) + row(2, ink.blue, paper.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
        ColorFilter.colorMatrix(ColorMatrix(rows))
    }
}

private val Paper.print: Print
    get() = when (this) {
        Paper.PARCHMENT -> Print(Color(0xFFFBF3E2), Color(0xFF1C1013))
        Paper.WHITE -> Print(Color.White, Color.Black)
        Paper.DARK -> Print(Color(0xFF170E11), Color(0xFFE9DCC6))
    }

private val Paper.fermata: FermataColors
    get() = when (this) {
        Paper.DARK -> FermataColors(arc = Color(0xFF5A4249), filled = Parchment, dot = Gold)
        else -> FermataColors(arc = Color(0xFFD5C5B4), filled = Wine, dot = Color(0xFFC08A1E))
    }

@Composable
fun ReaderScreen(model: AmadeusViewModel, camera: CameraPermission) {
    val reading = model.reading.collectAsStateWithLifecycle().value ?: return
    val settings by model.settings.collectAsStateWithLifecycle()
    val cameraFailed by model.cameraFailed.collectAsStateWithLifecycle()
    var controls by rememberSaveable { mutableStateOf(true) }
    var pageView by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = model::closeScore)
    KeepScreenOn()
    HideSystemBars(hidden = !controls && !pageView)
    // Turning a page means the player has started, so the controls get out of the way.
    LaunchedEffect(Unit) { model.turns.collect { controls = false } }

    val watching = settings.gesturesOn && camera.granted
    if (settings.gesturesOn && !camera.granted) LaunchedEffect(Unit) { camera.askOnce() }
    if (watching) {
        LaunchedEffect(Unit) { model.cameraStarted() }
        FaceCameraEffect(onFace = model::onFace, onUnavailable = model::cameraUnavailable)
    }

    // Without something focused, Android spends the first key press after a touch on finding
    // something to focus, and a pedal press would be lost.
    val focus = remember { FocusRequester() }
    LaunchedEffect(controls, pageView) { if (!pageView) focus.requestFocus() }

    Box(Modifier.fillMaxSize().background(settings.paper.print.paper).focusRequester(focus).focusable()) {
        Pages(model, reading, settings, onMiddleTap = { controls = !controls })

        if (watching && !cameraFailed) {
            LiveFermata(
                model.gesture.collectAsState(), settings.paper.fermata,
                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 14.dp, bottom = 8.dp).width(44.dp)
            )
        }

        AnimatedVisibility(
            controls, Modifier.align(Alignment.TopCenter),
            enter = slideInVertically(tween(220, easing = Settle)) { -it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(160)) { -it } + fadeOut(tween(160))
        ) { TopControls(reading, onBack = model::closeScore, onPageView = { pageView = true }) }

        AnimatedVisibility(
            controls, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(220, easing = Settle)) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(160))
        ) { BottomControls(model, reading, settings, camera, cameraFailed) }
    }

    if (pageView) PageViewSheet(settings, model::change, onDismiss = { pageView = false }, onGestures = { pageView = false; model.showGestures() })
}

@Composable
private fun Pages(model: AmadeusViewModel, reading: Reading, settings: Settings, onMiddleTap: () -> Unit) {
    val tapped by rememberUpdatedState(onMiddleTap)
    BoxWithConstraints(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).pointerInput(Unit) {
            detectTapGestures { at ->
                when {
                    at.x < size.width * 0.3f -> model.turn(Turn.BACK)
                    at.x > size.width * 0.7f -> model.turn(Turn.NEXT)
                    else -> tapped()
                }
            }
        }
    ) {
        val side = if (maxWidth > maxHeight * 1.15f && reading.score.pages > 1) 2 else 1
        LaunchedEffect(side) { model.showSideBySide(side) }
        if (reading.side != side) return@BoxWithConstraints

        val width = with(LocalDensity.current) { (maxWidth / side).roundToPx() }
        val height = with(LocalDensity.current) { maxHeight.roundToPx() }

        // The pages on either side are drawn ahead, so a turn is immediate.
        LaunchedEffect(reading.score.id, reading.place.page, width, height, settings.trimMargins) {
            val page = reading.place.page
            for (near in (page until page + 2 * side) + (page - side until page)) model.page(near, width, height)
        }

        // Each new page goes on top of the one it replaces.
        val layer = remember { floatArrayOf(0f) }
        AnimatedContent(
            reading.place,
            transitionSpec = {
                val onward = targetState.page > initialState.page || (targetState.page == initialState.page && targetState.half)
                when {
                    // Coming to or from half a page, only part of the picture changes: no movement.
                    initialState.half || targetState.half -> fadeIn(tween(140)) togetherWith ExitTransition.KeepUntilTransitionsFinished
                    else -> slideInHorizontally(tween(210, easing = Settle)) { if (onward) it else -it } togetherWith ExitTransition.KeepUntilTransitionsFinished
                }.apply { targetContentZIndex = ++layer[0] }
            },
            label = "page"
        ) { place -> Spread(model, place, side, reading.score.pages, width, height, settings) }
    }
}

@Composable
private fun Spread(model: AmadeusViewModel, place: Place, side: Int, pages: Int, width: Int, height: Int, settings: Settings) {
    val print = settings.paper.print
    Row(Modifier.fillMaxSize().background(print.paper)) {
        for (slot in 0 until side) {
            val page = place.page + slot
            Box(Modifier.weight(1f).fillMaxSize()) {
                if (place.half && side == 2 && slot == 0) {
                    Page(model, page + 2, pages, width, height, settings, print)
                } else {
                    Page(model, page, pages, width, height, settings, print)
                }
                if (place.half && side == 1) {
                    val rule = MaterialTheme.colorScheme.tertiary
                    val seam by produceState(-1f, page, width, height, settings.trimMargins) { value = model.seam(page, page + 1, width, height) }
                    Box(
                        Modifier.fillMaxSize().drawWithContent {
                            if (seam < 0f) return@drawWithContent
                            val y = size.height * seam
                            clipRect(bottom = y) {
                                drawRect(print.paper)
                                this@drawWithContent.drawContent()
                            }
                            drawLine(rule, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                        }
                    ) { Page(model, page + 1, pages, width, height, settings, print) }
                }
            }
        }
    }
}

@Composable
private fun Page(model: AmadeusViewModel, page: Int, pages: Int, width: Int, height: Int, settings: Settings, print: Print) {
    if (page !in 0 until pages) return
    val picture by produceState<ImageBitmap?>(model.cachedPage(page, width, height), page, width, height, settings.trimMargins) {
        value = model.page(page, width, height)
    }
    picture?.let {
        Image(it, stringResource(R.string.page_drawing, page + 1), Modifier.fillMaxSize(), contentScale = ContentScale.Fit, colorFilter = print.filter)
    }
}

@Composable
private fun TopControls(reading: Reading, onBack: () -> Unit, onPageView: () -> Unit) {
    Surface(color = Wine, contentColor = Parchment) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(reading.score.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (reading.score.composer.isNotEmpty()) {
                    Text(reading.score.composer, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onPageView) { Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.page_view)) }
        }
    }
}

@Composable
private fun BottomControls(model: AmadeusViewModel, reading: Reading, settings: Settings, camera: CameraPermission, cameraFailed: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp)) {
                if (reading.score.pages > reading.side) PageSlider(model, reading)
                val status = gestureStatus(model, settings, camera, cameraFailed)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.gestures), style = MaterialTheme.typography.titleMedium)
                        Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (settings.gesturesOn && !camera.granted) TextButton(camera.ask) { Text(stringResource(R.string.allow_camera)) }
                    val name = stringResource(R.string.gestures)
                    Switch(
                        settings.gesturesOn, { on -> model.change { it.copy(gesturesOn = on) } },
                        Modifier.semantics { contentDescription = name }
                    )
                }
            }
        }
    }
}

@Composable
private fun PageSlider(model: AmadeusViewModel, reading: Reading) {
    val pages = reading.score.pages
    var dragged by remember { mutableFloatStateOf(-1f) }
    val page = if (dragged >= 0f) dragged.roundToInt() else reading.place.page
    val label = if (reading.side == 2 && page + 1 < pages) {
        stringResource(R.string.pages_of, page + 1, page + 2, pages)
    } else {
        stringResource(R.string.page_of, page + 1, pages)
    }
    val name = stringResource(R.string.page)
    Text(label, style = MaterialTheme.typography.titleMedium)
    Slider(
        value = if (dragged >= 0f) dragged else reading.place.page.toFloat(),
        onValueChange = {
            dragged = it
            model.jumpTo(it.roundToInt())
        },
        onValueChangeFinished = { dragged = -1f },
        valueRange = 0f..(pages - 1).toFloat(),
        modifier = Modifier.semantics { contentDescription = name }
    )
}

@Composable
fun gestureStatus(model: AmadeusViewModel, settings: Settings, camera: CameraPermission, cameraFailed: Boolean): String {
    val gesture by model.gesture.collectAsState()
    return stringResource(
        when {
            !settings.gesturesOn -> R.string.status_off
            !camera.granted -> R.string.needs_camera
            cameraFailed -> R.string.status_no_camera
            else -> when (gesture.status) {
                Status.NO_FACE -> R.string.status_no_face
                Status.SETTLING -> R.string.status_settling
                Status.READY, Status.BUILDING -> R.string.status_ready
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageViewSheet(settings: Settings, change: ((Settings) -> Settings) -> Unit, onDismiss: () -> Unit, onGestures: () -> Unit) {
    ModalBottomSheet(onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(stringResource(R.string.paper), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Paper.entries.forEachIndexed { i, paper ->
                    SegmentedButton(
                        selected = settings.paper == paper,
                        onClick = { change { it.copy(paper = paper) } },
                        shape = SegmentedButtonDefaults.itemShape(i, Paper.entries.size)
                    ) {
                        Text(
                            stringResource(
                                when (paper) {
                                    Paper.PARCHMENT -> R.string.paper_parchment
                                    Paper.WHITE -> R.string.paper_white
                                    Paper.DARK -> R.string.paper_dark
                                }
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            SwitchRow(stringResource(R.string.half_pages), stringResource(R.string.half_pages_about), settings.halfPages) { on -> change { it.copy(halfPages = on) } }
            SwitchRow(stringResource(R.string.trim_margins), null, settings.trimMargins) { on -> change { it.copy(trimMargins = on) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onGestures, Modifier.height(48.dp)) { Text(stringResource(R.string.gesture_setup)) }
        }
    }
}

@Composable
fun SwitchRow(title: String, about: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (about != null) Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onCheckedChange = null)
    }
}
