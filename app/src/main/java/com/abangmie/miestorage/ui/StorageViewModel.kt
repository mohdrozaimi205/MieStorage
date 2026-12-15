package com.abangmie.miestorage.ui

import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abangmie.miestorage.data.AppItem
import com.abangmie.miestorage.data.Cat
import com.abangmie.miestorage.data.FileItem
import com.abangmie.miestorage.data.StorageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { MAIN, DETAIL, APPS }

data class UiState(
    val scanning: Boolean = false,
    val scanned: Boolean = false,
    val total: Long = 0,
    val used: Long = 0,
    val sizes: Map<Cat, Long> = emptyMap(),
    val usageAccess: Boolean = false,
    val apps: List<AppItem> = emptyList(),
    val screen: Screen = Screen.MAIN,
    val detail: Cat? = null,
    val files: List<FileItem> = emptyList(),
    val loadingFiles: Boolean = false,
    val checked: Set<Uri> = emptySet(),
    val freedNote: String? = null,
)

class StorageViewModel(app: Application) : AndroidViewModel(app) {

    val repo = StorageRepository(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var scanJob: Job? = null
    private var lastUsed = 0L

    fun scan(force: Boolean = false) {
        if (force) scanJob?.cancel() else if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _state.update { it.copy(scanning = true, sizes = emptyMap()) }
            withContext(Dispatchers.IO) {
                val (total, free) = repo.totalAndFree()
                val used = total - free
                _state.update { it.copy(total = total, used = used, usageAccess = repo.hasUsageAccess()) }
                val sizes = linkedMapOf<Cat, Long>()
                fun put(c: Cat, v: Long) {
                    sizes[c] = v
                    _state.update { it.copy(sizes = LinkedHashMap(sizes)) }
                }
                val (apps, cache, list) = repo.appStats()
                put(Cat.APPS, apps)
                for (c in listOf(Cat.PHOTOS, Cat.VIDEOS, Cat.AUDIO, Cat.DOWNLOADS)) put(c, repo.sizeOf(c))
                put(Cat.CACHE, cache)
                put(Cat.TRASH, repo.sizeOf(Cat.TRASH))
                put(Cat.SYSTEM, (used - sizes.values.sum()).coerceAtLeast(0))
                val freed = if (lastUsed > 0 && lastUsed - used > 50_000_000) lastUsed - used else 0
                lastUsed = used
                _state.update {
                    it.copy(
                        scanning = false, scanned = true, apps = list,
                        freedNote = if (freed > 0) "${fmt(freed)} dibebaskan" else it.freedNote,
                    )
                }
            }
        }
    }

    fun onResume() {
        val access = repo.hasUsageAccess()
        val s = _state.value
        if (!s.scanned) scan()
        else if (access != s.usageAccess) scan()
        else refreshQuiet()
    }

    /** Imbas semula tanpa kosongkan bar, supaya animasi zarah nampak bila saiz turun. */
    fun refreshQuiet() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            val (total, free) = repo.totalAndFree()
            val used = total - free
            val (apps, cache, list) = repo.appStats()
            val sizes = linkedMapOf<Cat, Long>()
            sizes[Cat.APPS] = apps
            for (c in listOf(Cat.PHOTOS, Cat.VIDEOS, Cat.AUDIO, Cat.DOWNLOADS)) sizes[c] = repo.sizeOf(c)
            sizes[Cat.CACHE] = cache
            sizes[Cat.TRASH] = repo.sizeOf(Cat.TRASH)
            sizes[Cat.SYSTEM] = (used - sizes.values.sum()).coerceAtLeast(0)
            val freed = if (lastUsed > 0 && lastUsed - used > 50_000_000) lastUsed - used else 0
            lastUsed = used
            _state.update {
                it.copy(
                    total = total, used = used, sizes = sizes, apps = list,
                    usageAccess = repo.hasUsageAccess(),
                    freedNote = if (freed > 0) "${fmt(freed)} dibebaskan" else it.freedNote,
                )
            }
            _state.value.detail?.let { if (_state.value.screen == Screen.DETAIL) loadFiles(it) }
        }
    }

    fun open(cat: Cat) {
        when (cat) {
            Cat.APPS, Cat.CACHE -> _state.update { it.copy(screen = Screen.APPS) }
            else -> {
                _state.update { it.copy(screen = Screen.DETAIL, detail = cat, files = emptyList(), checked = emptySet()) }
                if (cat != Cat.SYSTEM) loadFiles(cat)
            }
        }
    }

    fun openApps() = _state.update { it.copy(screen = Screen.APPS) }

    fun back() = _state.update { it.copy(screen = Screen.MAIN, checked = emptySet()) }

    private fun loadFiles(cat: Cat) {
        viewModelScope.launch {
            _state.update { it.copy(loadingFiles = true) }
            val files = withContext(Dispatchers.IO) { repo.largestFiles(cat) }
            _state.update { s ->
                s.copy(files = files, loadingFiles = false, checked = s.checked.filter { u -> files.any { it.uri == u } }.toSet())
            }
        }
    }

    fun toggle(uri: Uri) = _state.update {
        it.copy(checked = if (uri in it.checked) it.checked - uri else it.checked + uri)
    }

    fun checkAll() = _state.update { it.copy(checked = it.files.map { f -> f.uri }.toSet()) }

    /** Permintaan sistem untuk pindah ke Trash, atau padam terus jika dalam kategori Trash. */
    fun removeRequest(all: Boolean = false): PendingIntent? {
        val s = _state.value
        val uris = if (all) s.files.map { it.uri } else s.checked.toList()
        if (uris.isEmpty()) return null
        return try {
            if (s.detail == Cat.TRASH) repo.deleteRequest(uris) else repo.trashRequest(uris)
        } catch (_: Exception) {
            null
        }
    }

    fun afterRemove() {
        _state.update { it.copy(checked = emptySet()) }
        refreshQuiet()
    }

    fun clearNote() = _state.update { it.copy(freedNote = null) }
}

fun fmt(b: Long): String = when {
    b >= 1_000_000_000 -> String.format("%.1f GB", b / 1e9)
    b >= 1_000_000 -> "${(b / 1e6).toInt()} MB"
    b > 0 -> "${maxOf(1, (b / 1e3).toInt())} KB"
    else -> "0 GB"
}
