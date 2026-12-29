package com.migal.tv

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VolumeKind { INTERNAL, SD, USB }

enum class MediaKind { PHOTO, GIF, VIDEO }

data class VolumeInfo(
    val kind: VolumeKind,
    val label: String,
    val root: String,
    val totalBytes: Long,
    val freeBytes: Long,
)

data class MediaEntry(
    val path: String,
    val fileName: String,
    val title: String,
    val folderPath: String,
    val folderName: String,
    val kind: MediaKind,
    val volume: VolumeKind,
    val volumeLabel: String,
    val size: Long,
    val takenAt: Long,
    val durationMs: Long,
    val mime: String,
)

data class Trashed(
    val originalPath: String,
    val trashPath: String,
    val fileName: String,
    val title: String,
    val kind: MediaKind,
    val volume: VolumeKind,
    val volumeLabel: String,
    val size: Long,
    val takenAt: Long,
    val deletedAt: Long,
    val mime: String,
)

data class PersonGroup(
    val id: String,
    val name: String,
    val coverPath: String,
    val paths: List<String>,
)

data class Settings(
    val groupFaces: Boolean = true,
    val onlyWhileCharging: Boolean = true,
    val loopVideos: Boolean = true,
    val themeColor: String = "orange",
    val themeShade: Int = 0,
    val themeHue: Int = 0,
    val sidebarColor: String = "",
    val sidebarShade: Int = 0,
    val sidebarHue: Int = 0,
    val sidebarAlpha: Int = 70,
    val pageLevel: Int = 0,
    val pageHue: Int = 0,
    val excludedFolders: List<String> = emptyList(),
    val splashPath: String = "",
    val homeBackground: String = "",
    val covers: Map<String, String> = emptyMap(),
    val explorerPackage: String = "",
    val explorerLabel: String = "",
    val screensaverFolder: String = "",
    val screensaverSpeed: Float = 0f,
    val screensaverFavorites: Boolean = false,
    val clockCorner: String = "upper-left",
    val weatherCorner: String = "upper-right",
    val weatherMode: String = "current",
    val weatherCity: String = "",
    val weatherKey: String = "",
)

data class Library(
    val entries: List<MediaEntry> = emptyList(),
    val trash: List<Trashed> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val people: List<PersonGroup> = emptyList(),
    val volumes: List<VolumeInfo> = emptyList(),
    val settings: Settings = Settings(),
    val accessGranted: Boolean = false,
    val scanning: Boolean = false,
)

sealed interface Screen {
    data object Photos : Screen
    data class Storage(val removable: Boolean) : Screen
    data object Favorites : Screen
    data object Trash : Screen
    data object Volumes : Screen
    data class VolumeRoot(val root: String) : Screen
    data class Folder(val path: String) : Screen
    data class Person(val id: String) : Screen
}

sealed interface Tile {
    val key: String

    data class VolumeTile(
        val volume: VolumeInfo,
        val count: Int,
        val cover: String?,
    ) : Tile {
        override val key = "vol:${volume.root}"
    }

    data class FolderTile(
        val path: String,
        val name: String,
        val count: Int,
        val cover: String?,
        val volume: VolumeKind,
    ) : Tile {
        override val key = "dir:$path"
    }

    data class PersonTile(
        val person: PersonGroup,
    ) : Tile {
        override val key = "person:${person.id}"
    }

    data class MediaTile(val entry: MediaEntry) : Tile {
        override val key = "media:${entry.path}"
    }

    data class TrashTile(val item: Trashed) : Tile {
        override val key = "trash:${item.trashPath}"
    }
}

fun VolumeKind.shortLabel(): String = when (this) {
    VolumeKind.INTERNAL -> "Internal"
    VolumeKind.SD -> "SD"
    VolumeKind.USB -> "USB"
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${kb.toInt()} KB"
    val mb = kb / 1024.0
    if (mb < 100) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    if (gb < 10) return String.format(Locale.US, "%.1f GB", gb)
    return "${gb.toInt()} GB"
}

fun formatWhen(ms: Long): String {
    if (ms <= 0L) return "Unknown date"
    return SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(ms))
}

fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

fun mediaKindOf(name: String, mime: String?): MediaKind? {
    val lower = name.lowercase(Locale.US)
    val type = mime?.lowercase(Locale.US).orEmpty()
    if (lower.endsWith(".gif") || type == "image/gif") return MediaKind.GIF
    if (type.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
        lower.endsWith(".webm") || lower.endsWith(".mov") || lower.endsWith(".m4v") ||
        lower.endsWith(".avi") || lower.endsWith(".3gp")
    ) return MediaKind.VIDEO
    if (type.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
        lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".heic") ||
        lower.endsWith(".heif") || lower.endsWith(".bmp")
    ) return MediaKind.PHOTO
    return null
}

fun prettyTitle(fileName: String): String {
    val dot = fileName.lastIndexOf('.')
    val stem = if (dot > 0) fileName.substring(0, dot) else fileName
    return stem.replace('_', ' ').replace('-', ' ').trim().ifEmpty { fileName }
}
