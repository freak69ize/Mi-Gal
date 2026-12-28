package com.migal.tv

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiState(
    val library: Library = Library(),
    val message: String? = null,
)

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LibraryStore(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var scheduled = false
    private var loadJob: Job? = null

    init {
        val cached = store.quickLibrary()
        if (cached != null) _state.value = UiState(library = cached)
        refresh()
    }

    fun faceStatus(): String = store.faceStatus()

    fun noteAccess() {
        store.rememberAccess()
        _state.update { it.copy(library = it.library.copy(accessGranted = true)) }
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (_state.value.library.entries.isEmpty()) {
                val cached = withContext(Dispatchers.IO) { store.quickLibrary() }
                if (cached != null) {
                    _state.update { it.copy(library = cached) }
                }
            }
            _state.update { it.copy(library = it.library.copy(scanning = true)) }
            val previous = _state.value.library
            val loaded = withContext(Dispatchers.IO) { loadLibrary(previous) }
            store.saveCatalog(loaded.entries, loaded.volumes)
            _state.update { it.copy(library = loaded) }
            if (!scheduled) {
                scheduled = true
                FaceWorker.schedule(getApplication(), loaded.settings.copy(groupFaces = false))
            }
        }
    }

    fun report(text: String) {
        say(text)
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun setScreensaver(path: String) {
        val name = File(path).name.ifEmpty { "folder" }
        updateSettings(_state.value.library.settings.copy(screensaverFolder = path))
        say("Screensaver set to $name")
    }

    fun updateSettings(settings: Settings) {
        val previous = _state.value.library.settings
        store.saveSettings(settings)
        _state.update { it.copy(library = it.library.copy(settings = settings)) }
        val hiddenChanged = previous.excludedFolders != settings.excludedFolders
        if (hiddenChanged) refresh()
    }

    fun excludeFromUri(uri: Uri) {
        var path = folderPath(getApplication(), uri)
        if (path.isNullOrEmpty()) {
            say("Couldn't read that folder")
            return
        }
        val picked = File(path)
        if (picked.isFile) path = picked.parent ?: path
        val settings = _state.value.library.settings
        if (path in settings.excludedFolders) return
        updateSettings(settings.copy(excludedFolders = settings.excludedFolders + path))
        say("Hiding ${File(path).name}")
    }

    fun importSplash(uri: Uri) {
        val ext = splashExtension(uri)
        val path = saveImage(uri, "splash.$ext") ?: run {
            say("Couldn't read that splash")
            return
        }
        updateSettings(_state.value.library.settings.copy(splashPath = path))
    }

    fun importHomeBackground(uri: Uri) {
        val path = saveImage(uri, "home-bg.${splashExtension(uri)}") ?: run {
            say("Couldn't read that image")
            return
        }
        updateSettings(_state.value.library.settings.copy(homeBackground = path))
    }

    fun importCover(key: String, uri: Uri) {
        val safe = key.hashCode().toUInt().toString(16)
        val path = saveImage(uri, "covers/$safe.img") ?: run {
            say("Couldn't read that image")
            return
        }
        val settings = _state.value.library.settings
        updateSettings(settings.copy(covers = settings.covers + (key to path)))
    }

    private fun splashExtension(uri: Uri): String {
        val context = getApplication<Application>()
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        val name = uri.lastPathSegment?.lowercase().orEmpty()
        return when {
            mime == "image/gif" || name.endsWith(".gif") -> "gif"
            mime.startsWith("video/") || name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") -> "mp4"
            mime == "image/png" || name.endsWith(".png") -> "png"
            mime == "image/webp" || name.endsWith(".webp") -> "webp"
            else -> "jpg"
        }
    }

    private fun saveImage(uri: Uri, name: String): String? {
        val context = getApplication<Application>()
        val dest = File(context.filesDir, name)
        return try {
            dest.parentFile?.mkdirs()
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { stream -> dest.outputStream().use { stream.copyTo(it) } }
            if (dest.length() > 0L) dest.absolutePath else null
        } catch (_: Exception) {
            null
        }
    }

    private fun folderPath(context: android.content.Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        val decoded = Uri.decode(uri.toString())
        val storage = decoded.indexOf("/storage/")
        if (storage >= 0) {
            var path = decoded.substring(storage)
            val end = path.indexOfAny(charArrayOf('?', '#'))
            if (end >= 0) path = path.substring(0, end)
            return path
        }
        val id = try {
            when {
                DocumentsContract.isTreeUri(uri) -> DocumentsContract.getTreeDocumentId(uri)
                DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.getDocumentId(uri)
                else -> null
            }
        } catch (_: Exception) {
            null
        } ?: return null
        if (id.startsWith("raw:")) return id.removePrefix("raw:")
        val split = id.split(":", limit = 2)
        if (split.size != 2) return null
        val root = if (split[0].equals("primary", true)) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/${split[0]}"
        }
        return if (split[1].isEmpty()) root else "$root/${split[1]}"
    }

    fun toggleFavorite(path: String) {
        val next = store.favorites().toMutableSet()
        if (!next.add(path)) next.remove(path)
        store.saveFavorites(next)
        _state.update { it.copy(library = it.library.copy(favorites = next)) }
    }

    fun trash(entry: MediaEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val root = volumeRoot(entry.path) ?: run {
                say("Couldn't find the storage for this file")
                return@launch
            }
            val moved = FileOps.moveToTrash(File(entry.path), File(root))
            if (moved == null) {
                say("Couldn't move that file to trash")
                return@launch
            }
            val items = store.trash().toMutableList()
            items.add(
                Trashed(
                    originalPath = entry.path,
                    trashPath = moved.absolutePath,
                    fileName = entry.fileName,
                    title = entry.title,
                    kind = entry.kind,
                    volume = entry.volume,
                    volumeLabel = entry.volumeLabel,
                    size = entry.size,
                    takenAt = entry.takenAt,
                    deletedAt = System.currentTimeMillis(),
                    mime = entry.mime,
                ),
            )
            store.saveTrash(items)
            FileOps.scan(getApplication(), listOf(entry.path, moved.absolutePath))
            say("Moved “${entry.title}” to trash")
            reloadQuiet()
        }
    }

    fun restore(item: Trashed) {
        viewModelScope.launch(Dispatchers.IO) {
            val original = File(item.originalPath)
            val ok = FileOps.restore(File(item.trashPath), original)
            if (!ok) {
                say("Couldn't restore that file")
                return@launch
            }
            store.saveTrash(store.trash().filter { it.trashPath != item.trashPath })
            FileOps.scan(getApplication(), listOf(item.trashPath, original.absolutePath))
            say("Restored “${item.title}”")
            reloadQuiet()
        }
    }

    fun purge(items: List<Trashed>) {
        viewModelScope.launch(Dispatchers.IO) {
            val paths = ArrayList<String>()
            items.forEach { item ->
                FileOps.deleteForever(File(item.trashPath))
                paths.add(item.trashPath)
            }
            val drop = items.map { it.trashPath }.toSet()
            store.saveTrash(store.trash().filter { it.trashPath !in drop })
            FileOps.scan(getApplication(), paths)
            say(if (items.size == 1) "Deleted forever from ${items.first().volumeLabel}" else "Trash emptied")
            reloadQuiet()
        }
    }

    fun deleteFolder(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(path)
            val prefix = dir.absolutePath.trimEnd('/')
            val volumes = _state.value.library.volumes
            if (!dir.isDirectory || volumes.any { File(it.root).absolutePath == prefix }) {
                say("Couldn't delete that folder")
                return@launch
            }
            if (!dir.deleteRecursively() && dir.exists()) {
                say("Couldn't delete that folder")
                return@launch
            }
            store.saveFavorites(
                store.favorites().filterNot { it == prefix || it.startsWith("$prefix/") }.toSet(),
            )
            store.saveTrash(
                store.trash().filterNot {
                    it.originalPath == prefix || it.originalPath.startsWith("$prefix/") ||
                        it.trashPath == prefix || it.trashPath.startsWith("$prefix/")
                },
            )
            FileOps.scan(getApplication(), listOf(prefix))
            say("Deleted “${dir.name}”")
            reloadQuiet()
        }
    }

    fun copyTo(entry: MediaEntry, destDir: String) {
        transfer(entry, destDir, move = false)
    }

    fun moveTo(entry: MediaEntry, destDir: String) {
        transfer(entry, destDir, move = true)
    }

    fun createFolder(parent: String, name: String): Boolean {
        val dir = FileOps.mkdir(File(parent), name)
        return if (dir == null) {
            say("That folder already exists")
            false
        } else {
            say("Created “${dir.name}”")
            refresh()
            true
        }
    }

    fun shareUri(entryPath: String, mime: String): Pair<Uri, String>? {
        val file = File(entryPath)
        if (!file.isFile) return null
        val uri = FileProvider.getUriForFile(
            getApplication(),
            getApplication<Application>().packageName + ".fileprovider",
            file,
        )
        return uri to mime
    }

    private fun transfer(entry: MediaEntry, destDir: String, move: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val dest = File(destDir)
            val src = File(entry.path)
            if (!dest.isDirectory || !src.isFile) {
                say(if (move) "Couldn't move that file" else "Couldn't copy that file")
                return@launch
            }
            if (src.parent == dest.absolutePath && move) {
                say("Already in this folder")
                return@launch
            }
            val volume = Scanner.volumeFor(dest, _state.value.library.volumes)
            val result = if (move) FileOps.move(src, dest) else FileOps.copy(src, dest)
            if (result == null) {
                say(if (move) "Couldn't move that file" else "Couldn't copy that file")
                return@launch
            }
            if (move) {
                val favorites = store.favorites().toMutableSet()
                if (favorites.remove(entry.path)) {
                    favorites.add(result.absolutePath)
                    store.saveFavorites(favorites)
                }
                if (src.exists()) src.delete()
            }
            val library = _state.value.library
            val moved = if (move) relocated(entry, result, library.volumes) else null
            val entries = library.entries
                .filter { it.path != entry.path && (moved == null || it.path != moved.path) }
                .let { if (moved != null) it + moved else it }
            store.saveCatalog(entries, library.volumes)
            _state.update { it.copy(library = library.copy(entries = entries)) }
            FileOps.scan(getApplication(), listOf(entry.path, result.absolutePath))
            val label = volume?.label ?: "Storage"
            say(if (move) "Moved to $label / ${dest.name}" else "Copied to $label / ${dest.name}")
            reloadQuiet()
            if (move) {
                val latest = _state.value.library
                val kept = latest.entries.filter { item -> item.path != entry.path && File(item.path).isFile }
                val withDest = if (result.isFile && kept.none { it.path == result.absolutePath }) {
                    kept + relocated(entry, result, latest.volumes)
                } else {
                    kept
                }
                if (withDest != latest.entries) {
                    store.saveCatalog(withDest, latest.volumes)
                    _state.update { it.copy(library = latest.copy(entries = withDest)) }
                }
            }
        }
    }

    private fun relocated(entry: MediaEntry, file: File, volumes: List<VolumeInfo>): MediaEntry {
        val volume = Scanner.volumeFor(file, volumes)
        val folder = file.parentFile
        return entry.copy(
            path = file.absolutePath,
            fileName = file.name,
            folderPath = folder?.absolutePath ?: entry.folderPath,
            folderName = folder?.name ?: entry.folderName,
            volume = volume?.kind ?: entry.volume,
            volumeLabel = volume?.label ?: entry.volumeLabel,
            size = file.length(),
        )
    }

    private suspend fun reloadQuiet() {
        val loaded = loadLibrary(_state.value.library)
        store.saveCatalog(loaded.entries, loaded.volumes)
        _state.update { it.copy(library = loaded) }
    }

    private fun loadLibrary(previous: Library): Library {
        val context = getApplication<Application>()
        val settings = store.settings()
        val favorites = store.favorites()
        val trash = store.trash()
        val people = emptyList<PersonGroup>()
        val grantedNow = try {
            Scanner.hasAccess(context)
        } catch (_: Exception) {
            false
        }
        if (grantedNow) store.rememberAccess()
        val granted = grantedNow || store.accessRemembered()
        if (!granted) {
            return Library(
                trash = trash,
                favorites = favorites,
                settings = settings,
                accessGranted = false,
                scanning = false,
            )
        }
        return try {
            val scanned = Scanner.scan(context, settings.excludedFolders)
            val entries = if (scanned.isEmpty() && previous.entries.isNotEmpty()) previous.entries else scanned
            Library(
                entries = entries,
                trash = trash,
                favorites = favorites,
                people = people,
                volumes = Scanner.volumes(context).ifEmpty { previous.volumes },
                settings = settings,
                accessGranted = true,
                scanning = false,
            )
        } catch (_: Exception) {
            Library(
                entries = previous.entries,
                trash = trash,
                favorites = favorites,
                people = people,
                volumes = previous.volumes.ifEmpty {
                    runCatching { Scanner.volumes(context) }.getOrDefault(emptyList())
                },
                settings = settings,
                accessGranted = true,
                scanning = false,
            )
        }
    }

    private fun volumeRoot(path: String): String? {
        return Scanner.volumeFor(File(path), _state.value.library.volumes)?.root
            ?: _state.value.library.volumes.firstOrNull { path.startsWith(it.root) }?.root
    }

    private fun say(text: String) {
        _state.update { it.copy(message = text) }
    }
}
