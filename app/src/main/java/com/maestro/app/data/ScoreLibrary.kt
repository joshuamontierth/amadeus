package com.maestro.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** @property usualMs how long the player usually spends on each page, by page number from 0 */
data class Score(
    val id: String,
    val title: String,
    val composer: String,
    val pages: Int,
    val page: Int,
    val openedAt: Long,
    val usualMs: Map<Int, Long> = emptyMap()
)

/**
 * The scores in the app, most recently opened first. Each has a folder holding its own copy of the
 * PDF, a picture of its first page and what the app knows about it.
 */
class ScoreLibrary(private val context: Context) {
    private val root = File(context.filesDir, "scores")
    private val writing = Mutex()
    private val state = MutableStateFlow<List<Score>?>(null)

    /** Null until the library has been read. */
    val scores: StateFlow<List<Score>?> = state.asStateFlow()

    fun pdf(id: String) = File(folder(id), "score.pdf")
    fun cover(id: String) = File(folder(id), "cover.png")

    suspend fun load() = withContext(Dispatchers.IO) {
        writing.withLock {
            root.mkdirs()
            bringOldDocument()
            state.value = root.listFiles().orEmpty().mapNotNull(::read).sortedByDescending { it.openedAt }
        }
    }

    /** Copies a PDF in. The same file added twice stays one score. Throws if it can't be read. */
    suspend fun add(uri: Uri): Score = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Untitled"
        add(titleFrom(name), "") { context.contentResolver.openInputStream(uri) ?: error("can't open $uri") }
    }

    suspend fun addSample(): Score = withContext(Dispatchers.IO) {
        add("Prelude in C major", "J. S. Bach, BWV 846") { context.assets.open("sample_score.pdf") }
    }

    private suspend fun add(title: String, composer: String, open: () -> InputStream): Score = writing.withLock {
        val id = UUID.randomUUID().toString()
        val folder = folder(id).apply { mkdirs() }
        try {
            open().use { from -> pdf(id).outputStream().use { from.copyTo(it) } }
            val same = state.value.orEmpty().firstOrNull { it.title == title && pdf(it.id).length() == pdf(id).length() }
            if (same != null) {
                folder.deleteRecursively()
                return@withLock same
            }
            val pages = saveCover(id)
            Score(id, title, composer, pages, page = 0, openedAt = System.currentTimeMillis()).also(::put)
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw e
        }
    }

    suspend fun update(id: String, change: (Score) -> Score) = withContext(Dispatchers.IO) {
        writing.withLock { state.value?.firstOrNull { it.id == id }?.let { put(change(it)) } }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        writing.withLock {
            state.value = state.value?.filter { it.id != id }
            folder(id).deleteRecursively()
        }
    }

    private fun folder(id: String) = File(root, id)

    private fun put(score: Score) {
        val json = JSONObject()
            .put("title", score.title)
            .put("composer", score.composer)
            .put("pages", score.pages)
            .put("page", score.page)
            .put("openedAt", score.openedAt)
            .put("usualMs", JSONObject(score.usualMs.mapKeys { it.key.toString() }))
        // Written beside and moved over, so a crash can't leave half a file.
        val target = File(folder(score.id), INFO)
        val fresh = File(folder(score.id), "$INFO.new")
        fresh.writeText(json.toString())
        fresh.renameTo(target)
        state.value = (state.value.orEmpty().filter { it.id != score.id } + score).sortedByDescending { it.openedAt }
    }

    private fun read(folder: File): Score? = runCatching {
        val json = JSONObject(File(folder, INFO).readText())
        val times = json.optJSONObject("usualMs") ?: JSONObject()
        Score(
            id = folder.name,
            title = json.getString("title"),
            composer = json.optString("composer"),
            pages = json.getInt("pages"),
            page = json.optInt("page"),
            openedAt = json.optLong("openedAt"),
            usualMs = times.keys().asSequence().associate { it.toInt() to times.getLong(it) }
        )
    }.getOrNull()

    /** Returns the number of pages. */
    private fun saveCover(id: String): Int = PdfPages(pdf(id)).use { pdf ->
        val picture = pdf.render(0, COVER_WIDTH, COVER_WIDTH * 2, trim = false)
        cover(id).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        pdf.count
    }

    /** Versions before 0.3 kept a single open document. */
    private fun bringOldDocument() {
        val old = File(context.filesDir, "current.pdf")
        if (!old.exists()) return
        val prefs = context.getSharedPreferences("maestro_doc", Context.MODE_PRIVATE)
        val id = UUID.randomUUID().toString()
        folder(id).mkdirs()
        val name = prefs.getString("name", null) ?: "Untitled"
        val kept = name != "Sample Score" && old.renameTo(pdf(id)) && runCatching {
            val pages = saveCover(id)
            put(Score(id, titleFrom(name), "", pages, prefs.getInt("page", 0).coerceIn(0, pages - 1), System.currentTimeMillis()))
        }.isSuccess
        if (!kept) folder(id).deleteRecursively()
        old.delete()
        prefs.edit().clear().apply()
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    companion object {
        private const val INFO = "info.json"
        private const val COVER_WIDTH = 480

        fun titleFrom(fileName: String): String =
            fileName.removeSuffix(".pdf").removeSuffix(".PDF").replace('_', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { "Untitled" }
    }
}
