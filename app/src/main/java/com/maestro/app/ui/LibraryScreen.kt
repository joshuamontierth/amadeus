package com.maestro.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maestro.app.AmadeusViewModel
import com.maestro.app.BuildConfig
import com.maestro.app.R
import com.maestro.app.data.Score
import com.maestro.app.ui.theme.Gold
import com.maestro.app.ui.theme.OnGold
import com.maestro.app.ui.theme.Parchment
import com.maestro.app.ui.theme.Wine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val OnWineFermata = FermataColors(arc = Parchment.copy(alpha = 0.3f), filled = Parchment, dot = Gold)

@Composable
fun LibraryScreen(model: AmadeusViewModel) {
    val scores by model.scores.collectAsStateWithLifecycle()
    val adding by model.adding.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.add(it) }
    val pick = { picker.launch(arrayOf("application/pdf")) }

    var editing by remember { mutableStateOf<Score?>(null) }
    var removing by remember { mutableStateOf<Score?>(null) }
    var about by rememberSaveable { mutableStateOf(false) }

    val list = scores
    when {
        list == null -> Box(Modifier.fillMaxSize().background(Wine))
        list.isEmpty() -> EmptyLibrary(adding, onAdd = pick, onSample = model::openSample)
        else -> ScoreList(
            list, adding,
            cover = model::cover,
            onOpen = model::open,
            onAdd = pick,
            onGestures = model::showGestures,
            onAbout = { about = true },
            onEdit = { editing = it },
            onRemove = { removing = it }
        )
    }

    editing?.let { score ->
        EditDialog(score, onDismiss = { editing = null }) { title, composer ->
            model.rename(score.id, title, composer)
            editing = null
        }
    }
    removing?.let { score ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.remove_title, score.title)) },
            text = { Text(stringResource(R.string.remove_body)) },
            confirmButton = {
                TextButton(onClick = { model.remove(score.id); removing = null }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (about) AboutDialog { about = false }
}

@Composable
private fun EmptyLibrary(adding: Boolean, onAdd: () -> Unit, onSample: () -> Unit) {
    val glance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(500)
        glance.animateTo(0.43f, tween(420, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
    }
    Column(
        Modifier.fillMaxSize().background(Wine).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Fermata(OnWineFermata, Modifier.widthIn(max = 280.dp).fillMaxWidth(0.62f), lean = { glance.value })
        Spacer(Modifier.height(40.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium, color = Parchment)
        Spacer(Modifier.height(32.dp))
        if (adding) {
            CircularProgressIndicator(color = Gold)
        } else {
            GoldButton(stringResource(R.string.add_pdf), onAdd)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onSample, colors = ButtonDefaults.textButtonColors(contentColor = Parchment)) {
                Text(stringResource(R.string.try_sample))
            }
        }
    }
}

@Composable
private fun ScoreList(
    scores: List<Score>,
    adding: Boolean,
    cover: (String) -> File,
    onOpen: (Score) -> Unit,
    onAdd: () -> Unit,
    onGestures: () -> Unit,
    onAbout: () -> Unit,
    onEdit: (Score) -> Unit,
    onRemove: (Score) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(360.dp),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "current") {
            Current(scores.first(), cover(scores.first().id), onOpen, onGestures, onAbout)
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "heading") {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.scores), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                FilledTonalButton(onClick = onAdd, enabled = !adding, modifier = Modifier.height(48.dp)) {
                    if (adding) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add_pdf))
                }
            }
        }
        items(scores, key = { it.id }) { score ->
            ScoreRow(score, cover(score.id), { onOpen(score) }, { onEdit(score) }, { onRemove(score) }, Modifier.animateItem())
        }
    }
}

/** The score opened last, ready to go on with. */
@Composable
private fun Current(score: Score, cover: File, onOpen: (Score) -> Unit, onGestures: () -> Unit, onAbout: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    Column(Modifier.fillMaxWidth().background(Wine).padding(top = safe.calculateTopPadding())) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Fermata(OnWineFermata, Modifier.width(36.dp))
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onGestures, colors = ButtonDefaults.textButtonColors(contentColor = Parchment), modifier = Modifier.height(48.dp)) {
                Text(stringResource(R.string.gestures))
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.about), tint = Parchment)
                }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.about)) }, onClick = { menu = false; onAbout() })
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 560.dp
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        score.title,
                        style = if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displaySmall,
                        color = Parchment, maxLines = 4, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    if (score.composer.isNotEmpty()) {
                        Text(score.composer, style = MaterialTheme.typography.bodyLarge, color = Parchment)
                    }
                    Text(
                        stringResource(R.string.page_of, score.page + 1, score.pages),
                        style = MaterialTheme.typography.bodyLarge, color = Parchment.copy(alpha = 0.78f)
                    )
                    Spacer(Modifier.height(24.dp))
                    GoldButton(stringResource(R.string.keep_playing)) { onOpen(score) }
                }
                Cover(
                    cover,
                    Modifier.width(if (wide) 200.dp else 116.dp).shadow(12.dp, RoundedCornerShape(3.dp)).clickable { onOpen(score) }
                )
            }
        }
    }
}

@Composable
private fun ScoreRow(score: Score, cover: File, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(cover, Modifier.width(48.dp).shadow(2.dp, RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(
                score.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val pages = pluralStringResource(R.plurals.page_count, score.pages, score.pages)
            Text(
                if (score.composer.isEmpty()) pages else stringResource(R.string.joined, score.composer, pages),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_for, score.title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.edit_details)) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text(stringResource(R.string.remove)) }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

@Composable
private fun Cover(file: File, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    val shown = picture
    val shape = RoundedCornerShape(3.dp)
    if (shown == null) {
        Box(modifier.aspectRatio(0.707f).clip(shape).background(Color.White))
    } else {
        Image(shown, contentDescription = null, modifier.aspectRatio(shown.width / shown.height.toFloat()).clip(shape), contentScale = ContentScale.Fit)
    }
}

@Composable
fun GoldButton(text: String, onClick: () -> Unit) {
    Button(
        onClick, Modifier.height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold),
        contentPadding = PaddingValues(horizontal = 28.dp)
    ) { Text(text) }
}

@Composable
private fun EditDialog(score: Score, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(score.title) }
    var composer by rememberSaveable { mutableStateOf(score.composer) }
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.title)) }, keyboardOptions = words)
                OutlinedTextField(composer, { composer = it }, label = { Text(stringResource(R.string.composer)) }, keyboardOptions = words, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, composer) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var licences by rememberSaveable { mutableStateOf(false) }
    val text by produceState("", licences) {
        if (licences) value = withContext(Dispatchers.IO) {
            listOf("MediaPipe, AndroidX and Kotlin" to "Apache-2.0.txt", "Besley" to "Besley-OFL.txt", "Hanken Grotesk" to "HankenGrotesk-OFL.txt")
                .joinToString("\n\n\n") { (name, file) ->
                    name + "\n\n" + context.assets.open("licenses/$file").bufferedReader().use { it.readText().trim() }
                }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (licences) R.string.licences else R.string.app_name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (licences) {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Default)
                } else {
                    Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.about_privacy))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            if (!licences) TextButton(onClick = { licences = true }) { Text(stringResource(R.string.licences)) }
        }
    )
}
