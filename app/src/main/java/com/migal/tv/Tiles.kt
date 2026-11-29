package com.migal.tv

import android.os.Environment
import java.io.File

fun tilesFor(library: Library, screen: Screen): List<Tile> {
    if (!library.accessGranted) return emptyList()
    return when (screen) {
        Screen.Photos -> storageTiles(library)
        is Screen.Storage -> {
            val kinds = if (screen.removable) setOf(VolumeKind.SD, VolumeKind.USB) else setOf(VolumeKind.INTERNAL)
            val narrowed = library.copy(entries = library.entries.filter { it.volume in kinds })
            if (screen.removable) folderOnlyTiles(narrowed) else homeTiles(narrowed)
        }
        Screen.Favorites -> picturesThenVideos(library.entries.filter { it.path in library.favorites })
        Screen.Trash -> trashTiles(library.trash)
        Screen.Volumes -> {
            val tiles = ArrayList<Tile>()
            for (volume in library.volumes) {
                if (volume.kind != VolumeKind.INTERNAL) continue
                val items = library.entries.filter { it.path.startsWith(volume.root) }
                tiles.add(Tile.VolumeTile(volume, items.size, coverOf(items)))
            }
            for ((volume, items) in uniqueExternal(library)) {
                tiles.add(Tile.VolumeTile(volume, items.size, coverOf(items)))
            }
            tiles
        }
        is Screen.VolumeRoot -> folderTiles(library, screen.root)
        is Screen.Folder -> folderTiles(library, screen.path)
        is Screen.Person -> {
            val person = library.people.firstOrNull { it.id == screen.id }
            val paths = person?.paths?.toSet().orEmpty()
            picturesThenVideos(library.entries.filter { it.path in paths })
        }
    }
}

fun visibleLibrary(library: Library): Library = library.withoutExcluded()

fun screenTitle(library: Library, screen: Screen): Pair<String, String> {
    if (!library.accessGranted) return "Mi-Gal" to "All files access is off"
    return when (screen) {
        Screen.Photos -> "Library" to "Internal storage and SD card"
        is Screen.Storage -> {
            val kinds = if (screen.removable) setOf(VolumeKind.SD, VolumeKind.USB) else setOf(VolumeKind.INTERNAL)
            val count = library.entries.count { it.volume in kinds }
            val title = if (screen.removable) "SD card / USB" else "Internal storage"
            title to "$count files"
        }
        Screen.Favorites -> {
            val count = library.entries.count { it.path in library.favorites }
            "Favorites" to if (count == 0) "Mark a heart to keep something close" else "$count saved"
        }
        Screen.Trash -> {
            val count = library.trash.size
            "Trash" to if (count == 0) "Nothing waiting to be recovered" else "$count can be restored or deleted forever"
        }
        Screen.Volumes -> "Folders" to "Internal storage, SD card, and USB"
        is Screen.VolumeRoot -> {
            val volume = library.volumes.firstOrNull { it.root == screen.root }
            val count = library.entries.count { it.path.startsWith(screen.root) }
            (volume?.label ?: "Storage") to "$count files"
        }
        is Screen.Folder -> {
            val name = File(screen.path).name
            val count = library.entries.count { it.folderPath == screen.path }
            name to "$count files"
        }
        is Screen.Person -> {
            val person = library.people.firstOrNull { it.id == screen.id }
            (person?.name ?: "Person") to "${person?.paths?.size ?: 0} photos grouped on this device"
        }
    }
}

fun sdParent(library: Library, screen: Screen): String? = when (screen) {
    is Screen.VolumeRoot -> library.volumes.firstOrNull { it.root == screen.root && it.kind == VolumeKind.SD }?.root
    is Screen.Folder -> {
        val volume = Scanner.volumeFor(File(screen.path), library.volumes)
        if (volume?.kind == VolumeKind.SD) screen.path else null
    }
    else -> null
}

fun sdFolders(library: Library): List<Pair<String, String>> {
    val roots = library.volumes.filter { it.kind == VolumeKind.SD }
    val dirs = LinkedHashMap<String, String>()
    for (root in roots) {
        dirs[root.root] = root.label
    }
    for (entry in library.entries) {
        if (entry.volume != VolumeKind.SD) continue
        var file = File(entry.folderPath)
        val guard = HashSet<String>()
        while (guard.add(file.absolutePath)) {
            val volume = roots.firstOrNull { file.absolutePath.startsWith(it.root) } ?: break
            if (file.name != FileOps.TRASH_DIR) {
                val relative = file.absolutePath.removePrefix(volume.root).trim('/')
                dirs[file.absolutePath] = if (relative.isEmpty()) volume.label else "${volume.label} / ${relative.replace('/', ' ')}"
            }
            file = file.parentFile ?: break
        }
    }
    return dirs.map { it.key to it.value }.sortedBy { it.second.lowercase() }
}

private fun storageTiles(library: Library): List<Tile> {
    val internalVolumes = library.volumes.filter { it.kind == VolumeKind.INTERNAL }
    val internal = library.entries.filter { it.volume == VolumeKind.INTERNAL }
    val tiles = ArrayList<Tile>()
    tiles.add(
        Tile.VolumeTile(
            volume = VolumeInfo(
                kind = VolumeKind.INTERNAL,
                label = "Internal storage",
                root = "internal-chooser",
                totalBytes = internalVolumes.sumOf { it.totalBytes },
                freeBytes = internalVolumes.sumOf { it.freeBytes },
            ),
            count = internal.size,
            cover = shownCover(library, "vol:internal-chooser", coverOf(internal)),
        ),
    )
    val removableVolumes = library.volumes.filter { it.kind != VolumeKind.INTERNAL }
    val removable = library.entries.filter { it.volume != VolumeKind.INTERNAL }
    tiles.add(
        Tile.VolumeTile(
            volume = VolumeInfo(
                kind = VolumeKind.SD,
                label = "SD card / USB",
                root = "removable-chooser",
                totalBytes = removableVolumes.sumOf { it.totalBytes },
                freeBytes = removableVolumes.sumOf { it.freeBytes },
            ),
            count = removable.size,
            cover = shownCover(library, "vol:removable-chooser", coverOf(removable)),
        ),
    )
    return tiles
}

private fun uniqueExternal(library: Library): List<Pair<VolumeInfo, List<MediaEntry>>> {
    val grouped = LinkedHashMap<String, MutableList<VolumeInfo>>()
    val result = ArrayList<Pair<VolumeInfo, List<MediaEntry>>>()
    for (volume in library.volumes) {
        if (volume.kind == VolumeKind.INTERNAL) continue
        grouped.getOrPut(storageKey(volume.root)) { ArrayList() }.add(volume)
    }
    for ((key, group) in grouped) {
        val prefix = "$key/"
        val items = library.entries.filter { entry ->
            val fileKey = storageKey(entry.path)
            fileKey == key || fileKey.startsWith(prefix)
        }
        if (items.isEmpty()) continue
        val hosts = group.filter { volume ->
            hasMedia(volume, items.filter { it.path.startsWith(volume.root) })
        }
        if (hosts.isEmpty()) continue
        val volume = hosts.minWith(compareBy({ !it.root.startsWith("/storage/") }, { it.root.length }))
        val unique = LinkedHashMap<String, MediaEntry>()
        for (entry in items) {
            val fileKey = storageKey(entry.path)
            val existing = unique[fileKey]
            if (existing == null || betterPath(entry.path, existing.path) == entry.path) unique[fileKey] = entry
        }
        result.add(volume to unique.values.toList())
    }
    return result
}

private fun storageKey(path: String): String {
    var rest = path.replace('\\', '/').trimEnd('/')
    val markers = arrayOf(
        "/mnt/media_rw/",
        "/mnt/runtime/default/",
        "/mnt/runtime/read/",
        "/mnt/runtime/write/",
        "/mnt/usb/",
        "/storage/",
    )
    var cut = -1
    var markerLength = 0
    for (marker in markers) {
        val index = rest.indexOf(marker)
        if (index >= 0 && (cut < 0 || index < cut)) {
            cut = index
            markerLength = marker.length
        }
    }
    if (cut >= 0) rest = rest.substring(cut + markerLength)
    return rest.lowercase(java.util.Locale.US)
}

private fun betterPath(candidate: String, current: String): String {
    val candidateStorage = candidate.startsWith("/storage/")
    val currentStorage = current.startsWith("/storage/")
    if (candidateStorage != currentStorage) return if (candidateStorage) candidate else current
    return if (candidate.length <= current.length) candidate else current
}

private fun hasMedia(volume: VolumeInfo, items: List<MediaEntry>): Boolean {
    if (items.isEmpty()) return false
    val dir = File(volume.root)
    if (!dir.isDirectory) return false
    val state = Environment.getExternalStorageState(dir)
    return state != Environment.MEDIA_REMOVED &&
        state != Environment.MEDIA_UNMOUNTED &&
        state != Environment.MEDIA_BAD_REMOVAL &&
        state != Environment.MEDIA_EJECTING &&
        state != Environment.MEDIA_UNMOUNTABLE
}

private fun Library.withoutExcluded(): Library {
    val excluded = settings.excludedFolders
    val entries = entries.filter { keptMedia(it.path, it.folderPath, excluded) }
    val people = people.mapNotNull { person ->
        val paths = person.paths.filter { path ->
            keptMedia(path, path.substringBeforeLast('/', ""), excluded)
        }
        if (paths.isEmpty()) null
        else person.copy(
            paths = paths,
            coverPath = if (person.coverPath in paths) person.coverPath else paths.first(),
        )
    }
    return copy(entries = entries, people = people)
}

private fun keptMedia(path: String, folderPath: String, excluded: List<String>): Boolean {
    if (Scanner.isHiddenMediaPath(path) || Scanner.isHiddenMediaPath(folderPath)) return false
    return !pathExcluded(path, folderPath, excluded)
}

private fun pathExcluded(path: String, folderPath: String, excluded: List<String>): Boolean {
    for (raw in excluded) {
        val root = raw.trimEnd('/')
        if (root.isEmpty()) continue
        if (path == root || path.startsWith("$root/") || folderPath == root || folderPath.startsWith("$root/")) {
            return true
        }
    }
    return false
}

private fun homeTiles(library: Library): List<Tile> {
    val live = library.entries
    val counts = HashMap<String, Int>()
    val pictures = LinkedHashMap<String, MutableList<MediaEntry>>()
    val paths = HashMap<String, String>()
    for (entry in live) {
        val key = storageKey(entry.folderPath)
        counts[key] = (counts[key] ?: 0) + 1
        val chosen = paths[key]
        if (chosen == null || betterPath(entry.folderPath, chosen) == entry.folderPath) paths[key] = entry.folderPath
        if (entry.kind == MediaKind.VIDEO) continue
        pictures.getOrPut(key) { ArrayList() }.add(entry)
    }
    val folders = pictures.map { (key, items) ->
        val path = paths[key] ?: items.first().folderPath
        val sample = items.firstOrNull { it.folderPath == path } ?: items.first()
        Tile.FolderTile(
            path = path,
            name = sample.folderName.ifEmpty { File(path).name },
            count = counts[key] ?: items.size,
            cover = shownCover(library, "dir:$path", coverOf(items)),
            volume = sample.volume,
        )
    }.sortedWith(compareBy({ it.volume.ordinal }, { it.name.lowercase() }))
    val nameCounts = folders.groupingBy { it.name }.eachCount()
    val labeled = folders.map { folder ->
        if ((nameCounts[folder.name] ?: 0) > 1) folder.copy(name = "${folder.name} · ${folder.volume.shortLabel()}") else folder
    }
    val liveKeys = HashSet<String>(live.size)
    for (entry in live) liveKeys.add(storageKey(entry.path))
    val people = library.people
        .filter { person -> person.paths.any { storageKey(it) in liveKeys } }
        .map { Tile.PersonTile(it) }
    return labeled + people + picturesThenVideos(live)
}

private fun folderOnlyTiles(library: Library): List<Tile> {
    val counts = HashMap<String, Int>()
    val groups = LinkedHashMap<String, MutableList<MediaEntry>>()
    val paths = HashMap<String, String>()
    for (entry in library.entries) {
        val key = storageKey(entry.folderPath)
        counts[key] = (counts[key] ?: 0) + 1
        val chosen = paths[key]
        if (chosen == null || betterPath(entry.folderPath, chosen) == entry.folderPath) paths[key] = entry.folderPath
        groups.getOrPut(key) { ArrayList() }.add(entry)
    }
    val folders = groups.map { (key, items) ->
        val path = paths[key] ?: items.first().folderPath
        val sample = items.firstOrNull { it.folderPath == path } ?: items.first()
        Tile.FolderTile(
            path = path,
            name = sample.folderName.ifEmpty { File(path).name },
            count = counts[key] ?: items.size,
            cover = shownCover(library, "dir:$path", coverOf(items)),
            volume = sample.volume,
        )
    }.sortedWith(compareBy({ it.name.lowercase() }))
    val nameCounts = folders.groupingBy { it.name }.eachCount()
    return folders.map { folder ->
        if ((nameCounts[folder.name] ?: 0) > 1) folder.copy(name = "${folder.name} · ${folder.volume.shortLabel()}") else folder
    }
}

private fun folderTiles(library: Library, path: String): List<Tile> {
    val prefix = if (path.endsWith("/")) path else "$path/"
    val childNames = LinkedHashSet<String>()
    val direct = ArrayList<MediaEntry>()
    for (entry in library.entries) {
        if (!entry.path.startsWith(prefix)) continue
        val rest = entry.path.removePrefix(prefix)
        val slash = rest.indexOf('/')
        if (slash < 0) direct.add(entry) else childNames.add(rest.substring(0, slash))
    }
    val folders = childNames.map { name ->
        val child = prefix + name
        val nested = library.entries.filter { it.path.startsWith(child) }
        Tile.FolderTile(
            path = child,
            name = name,
            count = nested.size,
            cover = shownCover(library, "dir:$child", coverOf(nested)),
            volume = nested.firstOrNull()?.volume ?: VolumeKind.INTERNAL,
        )
    }.sortedBy { it.name.lowercase() }
    return folders + picturesThenVideos(direct)
}

private fun picturesThenVideos(entries: List<MediaEntry>): List<Tile> {
    val unique = LinkedHashMap<String, MediaEntry>()
    for (entry in entries) {
        val key = storageKey(entry.path)
        val existing = unique[key]
        if (existing == null || betterPath(entry.path, existing.path) == entry.path) unique[key] = entry
    }
    val pictures = unique.values.filter { it.kind != MediaKind.VIDEO }.sortedByDescending { it.takenAt }
    val videos = unique.values.filter { it.kind == MediaKind.VIDEO }.sortedByDescending { it.takenAt }
    return (pictures + videos).map { Tile.MediaTile(it) }
}

private fun trashTiles(items: List<Trashed>): List<Tile> {
    val pictures = items.filter { it.kind != MediaKind.VIDEO }.sortedByDescending { it.deletedAt }
    val videos = items.filter { it.kind == MediaKind.VIDEO }.sortedByDescending { it.deletedAt }
    return (pictures + videos).map { Tile.TrashTile(it) }
}

private fun shownCover(library: Library, key: String, fallback: String?): String? {
    val custom = library.settings.covers[key]
    if (!custom.isNullOrEmpty() && File(custom).isFile) return custom
    return fallback
}

private fun coverOf(entries: List<MediaEntry>): String? {
    return entries.filter { it.kind != MediaKind.VIDEO }.maxByOrNull { it.takenAt }?.path
        ?: entries.maxByOrNull { it.takenAt }?.path
}
