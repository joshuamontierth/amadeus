package com.maestro.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.maestro.app.data.PdfPages
import com.maestro.app.data.Place
import com.maestro.app.data.Score
import com.maestro.app.data.ScoreLibrary
import com.maestro.app.data.Seam
import com.maestro.app.data.Settings
import com.maestro.app.data.SettingsStore
import com.maestro.app.gesture.Caution
import com.maestro.app.gesture.FaceSignals
import com.maestro.app.gesture.GestureEngine
import com.maestro.app.gesture.GestureOutput
import com.maestro.app.gesture.PageClock
import com.maestro.app.gesture.Status
import com.maestro.app.gesture.Turn
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { LIBRARY, READER, GESTURES }

/** The open score. [side] is how many pages are next to each other on screen. */
data class Reading(val score: Score, val place: Place, val side: Int = 1)

class AmadeusViewModel(app: Application) : AndroidViewModel(app) {
    private val library = ScoreLibrary(app)
    private val settingsStore = SettingsStore(app)

    val scores: StateFlow<List<Score>?> = library.scores
    val settings: StateFlow<Settings> = settingsStore.settings

    private val _screen = MutableStateFlow(Screen.LIBRARY)
    val screen: StateFlow<Screen> = _screen.asStateFlow()
    private var gesturesFrom = Screen.LIBRARY

    private val _reading = MutableStateFlow<Reading?>(null)
    val reading: StateFlow<Reading?> = _reading.asStateFlow()

    private val _adding = MutableStateFlow(false)
    val adding: StateFlow<Boolean> = _adding.asStateFlow()

    private val _gesture = MutableStateFlow(GestureOutput(Status.NO_FACE))
    /** Changes with every camera frame. */
    val gesture: StateFlow<GestureOutput> = _gesture.asStateFlow()

    private val _tried = MutableStateFlow<Turn?>(null)
    /** The last turn made on the gesture screen, where there are no pages to turn. */
    val tried: StateFlow<Turn?> = _tried.asStateFlow()

    private val _cameraFailed = MutableStateFlow(false)
    val cameraFailed: StateFlow<Boolean> = _cameraFailed.asStateFlow()

    private val messageChannel = Channel<Message>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    enum class Message { CANT_OPEN, CANT_ADD_SOME }

    init {
        viewModelScope.launch { library.load() }
    }

    // ------------------------------------------------------------- library

    fun cover(id: String) = library.cover(id)

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _adding.value = true
            val added = uris.mapNotNull { uri ->
                runCatching { library.add(uri) }.onFailure { Log.w(TAG, "Couldn't add a PDF", it) }.getOrNull()
            }
            _adding.value = false
            if (added.size < uris.size) messageChannel.send(if (uris.size == 1) Message.CANT_OPEN else Message.CANT_ADD_SOME)
            if (uris.size == 1) added.firstOrNull()?.let(::open)
        }
    }

    fun openSample() {
        viewModelScope.launch {
            _adding.value = true
            val sample = runCatching { library.addSample() }.getOrNull()
            _adding.value = false
            if (sample == null) messageChannel.send(Message.CANT_OPEN) else open(sample)
        }
    }

    fun rename(id: String, title: String, composer: String) {
        viewModelScope.launch { library.update(id) { it.copy(title = title.trim().ifEmpty { it.title }, composer = composer.trim()) } }
    }

    fun remove(id: String) {
        viewModelScope.launch { library.remove(id) }
    }

    // -------------------------------------------------------------- reader

    // PdfRenderer isn't thread-safe and rendering is heavy, so all of it happens on one thread.
    private val renderThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var pdf: PdfPages? = null
    private val pictures = object : LruCache<PageKey, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: PageKey, value: Bitmap) = value.allocationByteCount
    }

    private data class PageKey(val score: String, val page: Int, val width: Int, val height: Int, val trim: Boolean)

    @Volatile
    private var clock = PageClock()

    fun open(score: Score) {
        viewModelScope.launch {
            val opened = withContext(renderThread) {
                runCatching {
                    pdf?.close()
                    pictures.evictAll()
                    pdf = PdfPages(library.pdf(score.id))
                }.isSuccess
            }
            if (!opened) {
                messageChannel.send(Message.CANT_OPEN)
                return@launch
            }
            val now = SystemClock.elapsedRealtime()
            clock = PageClock(score.usualMs).apply { arrive(score.page, null, now) }
            _reading.value = Reading(score, Place(score.page.coerceIn(0, score.pages - 1)))
            _screen.value = Screen.READER
            library.update(score.id) { it.copy(openedAt = System.currentTimeMillis()) }
        }
    }

    fun turn(turn: Turn) {
        val now = _reading.value ?: return
        val halves = settings.value.halfPages
        val to = when (turn) {
            Turn.NEXT -> now.place.next(now.score.pages, now.side, halves)
            Turn.BACK -> now.place.back(now.side, halves)
        } ?: return
        moveTo(now, to, turn)
    }

    fun jumpTo(page: Int) {
        val now = _reading.value ?: return
        val first = page.coerceIn(0, now.score.pages - 1).let { it - it % now.side }
        if (now.place != Place(first)) moveTo(now, Place(first), null)
    }

    /** Called when the space for the score changes; pairs of pages start on the first page and every second one after. */
    fun showSideBySide(side: Int) = _reading.update { now ->
        if (now == null || now.side == side) now else now.copy(side = side, place = Place(now.place.page - now.place.page % side))
    }

    private val turnChannel = Channel<Turn>(Channel.CONFLATED)
    /** Turns the player has made, as opposed to pages they picked with the slider. */
    val turns = turnChannel.receiveAsFlow()

    private fun moveTo(from: Reading, to: Place, turn: Turn?) {
        _reading.value = from.copy(place = to)
        turn?.let(turnChannel::trySend)
        // Half a turn stays on the page being played, so the clock keeps running.
        if (to.page == from.place.page) return
        clock.arrive(to.page, turn, SystemClock.elapsedRealtime())
        val times = clock.usualMs.toMap()
        viewModelScope.launch { library.update(from.score.id) { it.copy(page = to.page, usualMs = times) } }
    }

    fun cachedPage(page: Int, width: Int, height: Int): ImageBitmap? =
        _reading.value?.let { pictures.get(PageKey(it.score.id, page, width, height, settings.value.trimMargins)) }?.asImageBitmap()

    /** Draws a page to fit [width] by [height] pixels, or returns null if there is no such page. */
    suspend fun page(page: Int, width: Int, height: Int): ImageBitmap? = picture(page, width, height)?.asImageBitmap()

    /** How far down to join the top of [coming] to the bottom of [playing], as a fraction of [height]. */
    suspend fun seam(playing: Int, coming: Int, width: Int, height: Int): Float {
        val below = picture(playing, width, height) ?: return 0.5f
        val above = picture(coming, width, height) ?: return 0.5f
        return withContext(Dispatchers.Default) { Seam.find(inkByRow(below, height), inkByRow(above, height)) }
    }

    /** Dark pixels in each row of [picture] as it sits, centred, in a space [height] pixels high. */
    private fun inkByRow(picture: Bitmap, height: Int): IntArray {
        val rows = IntArray(height)
        val line = IntArray(picture.width)
        val top = (height - picture.height) / 2
        for (y in 0 until picture.height) {
            if (y + top !in rows.indices) continue
            picture.getPixels(line, 0, line.size, 0, y, line.size, 1)
            rows[y + top] = line.count { Color.green(it) < 128 }
        }
        return rows
    }

    private suspend fun picture(page: Int, width: Int, height: Int): Bitmap? {
        val score = _reading.value?.score ?: return null
        if (page !in 0 until score.pages || width <= 0 || height <= 0) return null
        val key = PageKey(score.id, page, width, height, settings.value.trimMargins)
        return withContext(renderThread) {
            pictures.get(key) ?: runCatching { pdf?.render(page, width, height, key.trim) }
                .onFailure { Log.w(TAG, "Couldn't draw page $page", it) }.getOrNull()?.also { pictures.put(key, it) }
        }
    }

    // --------------------------------------------------- screens and settings

    fun closeScore() {
        _screen.value = Screen.LIBRARY
    }

    fun showGestures() {
        gesturesFrom = _screen.value
        _tried.value = null
        _screen.value = Screen.GESTURES
    }

    fun leaveGestures() {
        _screen.value = gesturesFrom
    }

    fun change(change: (Settings) -> Settings) = settingsStore.update(change)

    // ------------------------------------------------------------- gestures

    // Belongs to the camera's thread.
    private val engine = GestureEngine()
    private var engineStyle = settings.value.gestures

    /** One camera frame. Runs on the camera's thread. */
    fun onFace(face: FaceSignals?, atMs: Long) {
        val config = settings.value.gestures
        if (config != engineStyle) {
            engine.reset()
            engineStyle = config
        }
        val caution = if (_screen.value == Screen.READER) clock.caution(SystemClock.elapsedRealtime()) else Caution()
        val output = engine.onFrame(face, config, atMs, caution)
        _gesture.value = output
        val turn = output.turn ?: return
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (_screen.value == Screen.GESTURES) _tried.value = turn else turn(turn)
        }
    }

    fun clearTried() {
        _tried.value = null
    }

    fun cameraStarted() {
        _cameraFailed.value = false
        _gesture.value = GestureOutput(Status.NO_FACE)
    }

    fun cameraUnavailable() {
        _cameraFailed.value = true
    }

    override fun onCleared() {
        renderThread.executor.execute { pdf?.close() }
        renderThread.close()
    }

    private companion object {
        const val TAG = "Amadeus"
        const val CACHE_BYTES = 120 * 1024 * 1024
    }
}
