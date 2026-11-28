package com.migal.tv

import android.os.Environment
import java.io.File

fun tilesFor(library: Library, screen: Screen): List<Tile> {
    val library = library.withoutExcluded()
    if (!library.accessGranted) return emptyList()
    return when (screen) {
        Screen.Photos -> storageTiles(library)
        is Screen.Storage -> {
            val kinds = if (screen.removable) setOf(VolumeKind.SD, VolumeKind.USB) else setOf(VolumeKind.INTERNAL)
            homeTiles(library.copy(entries = library.entries.filter { it.volume in kinds }))
        }
        Screen.Favorites -> picturesThenVideos(library.entries.filter { it.path in library.favorites })
        Screen.Trash -> trashTiles(library.trash)
        Screen.Volumes -> library.volumes.mapNotNull { volume ->
            val items = library.entries.filter { it.path.startsWith(volume.root) }
            if (volume.kind != VolumeKind.INTERNAL && !hasMedia(volume, items)) return@mapNotNull null
            Tile.VolumeTile(volume, items.size, coverOf(items))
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

fun screenTitle(library: Library, screen: Screen): Pair<String, String> {
    val library = library.withoutExcluded()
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
    for (volume in library.volumes) {
        if (volume.kind == VolumeKind.INTERNAL) continue
        val items = library.entries.filter { it.path.startsWith(volume.root) }
        if (!hasMedia(volume, items)) continue
        tiles.add(
            Tile.VolumeTile(
                volume = volume,
                count = items.size,
                cover = shownCover(library, "vol:${volume.root}", coverOf(items)),
            ),
        )
    }
    return tiles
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
    if (Scanner.inAndroidFolder(path) || Scanner.inAndroidFolder(folderPath)) return false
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
    val folders = live
        .filter { it.kind != MediaKind.VIDEO }
        .groupBy { it.folderPath }
        .map { (path, items) ->
            val sample = items.first()
            Tile.FolderTile(
                path = path,
                name = sample.folderName.ifEmpty { File(path).name },
                count = live.count { it.folderPath == path },
                cover = shownCover(library, "dir:$path", coverOf(items)),
                volume = sample.volume,
            )
        }
        .sortedWith(compareBy({ it.volume.ordinal }, { it.name.lowercase() }))
    val counts = folders.groupingBy { it.name }.eachCount()
    val labeled = folders.map { folder ->
        if ((counts[folder.name] ?: 0) > 1) folder.copy(name = "${folder.name} · ${folder.volume.shortLabel()}") else folder
    }
    val people = library.people
        .filter { person -> person.paths.any { path -> live.any { it.path == path } } }
        .map { Tile.PersonTile(it) }
    return labeled + people + picturesThenVideos(live)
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
    val pictures = entries.filter { it.kind != MediaKind.VIDEO }.sortedByDescending { it.takenAt }
    val videos = entries.filter { it.kind == MediaKind.VIDEO }.sortedByDescending { it.takenAt }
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
