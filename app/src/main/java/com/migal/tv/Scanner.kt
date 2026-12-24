package com.migal.tv

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.Locale

object Scanner {
    private val skipNames = setOf("android", FileOps.TRASH_DIR.lowercase(Locale.US))

    internal fun inAndroidFolder(path: String): Boolean {
        if (path.contains("/Android/") || path.endsWith("/Android")) return true
        val lower = path.lowercase(Locale.US)
        return lower.contains("/android/") || lower.endsWith("/android")
    }

    internal fun isHiddenMediaPath(path: String): Boolean {
        if (inAndroidFolder(path)) return true
        val lower = path.lowercase(Locale.US)
        return lower.contains("android/data") || lower.contains("kodi") || lower.contains("addons")
    }

    fun hasAccess(context: Context): Boolean {
        if (allFilesAllowed(context)) return true
        if (Build.VERSION.SDK_INT >= 33) {
            if (granted(context, Manifest.permission.READ_MEDIA_IMAGES)) return true
            if (granted(context, Manifest.permission.READ_MEDIA_VIDEO)) return true
            if (Build.VERSION.SDK_INT >= 34 &&
                granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            ) return true
        }
        if (granted(context, Manifest.permission.READ_EXTERNAL_STORAGE)) return true
        // Some TVs show All files access as on, but the permission APIs still say no.
        // If the storage root can actually be listed, the switch worked.
        return storageListable()
    }

    private fun allFilesAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        try {
            if (Environment.isExternalStorageManager()) return true
        } catch (_: Exception) {
        }
        return try {
            val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
            val mode = ops.unsafeCheckOpNoThrow(
                "android:manage_external_storage",
                Process.myUid(),
                context.packageName,
            )
            mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_FOREGROUND
        } catch (_: Exception) {
            false
        }
    }

    private fun storageListable(): Boolean {
        val roots = listOfNotNull(
            runCatching { Environment.getExternalStorageDirectory() }.getOrNull(),
            File("/storage/emulated/0"),
        )
        for (dir in roots) {
            try {
                if (dir.isDirectory && dir.list() != null) return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun volumes(context: Context): List<VolumeInfo> {
        val found = ArrayList<VolumeInfo>()
        if (Build.VERSION.SDK_INT >= 30) {
            val manager = context.getSystemService(StorageManager::class.java)
            if (manager != null) {
                for (volume in manager.storageVolumes) {
                    val dir = volume.directory ?: continue
                    if (!dir.isDirectory) continue
                    val description = volume.getDescription(context) ?: dir.name
                    val kind = kindFor(dir, volume.isPrimary, volume.isRemovable, description)
                    found.add(info(kind, description, dir))
                }
            }
        }
        if (found.none { it.kind == VolumeKind.INTERNAL }) {
            val primary = Environment.getExternalStorageDirectory()
            if (primary != null && primary.isDirectory) {
                found.add(info(VolumeKind.INTERNAL, "Internal storage", primary))
            }
        }
        if (Build.VERSION.SDK_INT < 30) {
            val storage = File("/storage")
            storage.listFiles()?.forEach { dir ->
                if (!dir.isDirectory || !dir.canRead()) return@forEach
                val name = dir.name.lowercase(Locale.US)
                if (name == "emulated" || name == "self") return@forEach
                if (found.any { sameRoot(it.root, dir.path) }) return@forEach
                val kind = if (name.contains("usb")) VolumeKind.USB else VolumeKind.SD
                found.add(info(kind, if (kind == VolumeKind.USB) "USB drive" else "SD card", dir))
            }
        }
        return found.distinctBy { it.root }
    }

    fun scan(context: Context, excluded: Collection<String> = emptyList()): List<MediaEntry> {
        val vols = volumes(context)
        val byPath = LinkedHashMap<String, MediaEntry>()
        if (hasAccess(context)) {
            queryStore(context, vols, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, excluded, byPath)
            queryStore(context, vols, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, excluded, byPath)
            for (volume in vols) {
                if (underExcluded(volume.root, excluded)) continue
                if (volume.kind == VolumeKind.INTERNAL) {
                    val names = arrayOf(
                        "DCIM", "Pictures", "Movies", "Download", "Camera",
                        "Screenshots", "Video", "Videos",
                    )
                    for (name in names) {
                        val dir = File(volume.root, name)
                        if (dir.isDirectory) walk(dir, volume, 0, excluded, byPath)
                    }
                } else {
                    walk(File(volume.root), volume, 0, excluded, byPath)
                }
            }
        }
        return byPath.values.sortedByDescending { it.takenAt }
    }

    private fun queryStore(
        context: Context,
        vols: List<VolumeInfo>,
        uri: android.net.Uri,
        video: Boolean,
        excluded: Collection<String>,
        into: MutableMap<String, MediaEntry>,
    ) {
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        )
        val takenColumn = if (video) MediaStore.Video.VideoColumns.DATE_TAKEN else MediaStore.Images.ImageColumns.DATE_TAKEN
        projection.add(takenColumn)
        if (video) projection.add(MediaStore.Video.VideoColumns.DURATION)
        val cursor = try {
            context.contentResolver.query(uri, projection.toTypedArray(), null, null, null)
        } catch (_: Exception) {
            null
        } ?: return
        cursor.use {
            val dataIdx = it.getColumnIndex(MediaStore.MediaColumns.DATA)
            val nameIdx = it.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeIdx = it.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val sizeIdx = it.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val modIdx = it.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val bucketIdx = it.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val takenIdx = it.getColumnIndex(takenColumn)
            val durationIdx = if (video) it.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1
            while (it.moveToNext()) {
                try {
                    readRow(it, dataIdx, nameIdx, mimeIdx, sizeIdx, modIdx, bucketIdx, takenIdx, durationIdx, vols, excluded, into)
                } catch (_: Exception) {
                    // a bad row should not blank the library
                }
            }
        }
    }

    private fun readRow(
        cursor: android.database.Cursor,
        dataIdx: Int,
        nameIdx: Int,
        mimeIdx: Int,
        sizeIdx: Int,
        modIdx: Int,
        bucketIdx: Int,
        takenIdx: Int,
        durationIdx: Int,
        vols: List<VolumeInfo>,
        excluded: Collection<String>,
        into: MutableMap<String, MediaEntry>,
    ) {
        val path = if (dataIdx >= 0) cursor.getString(dataIdx) else null
        if (path.isNullOrEmpty() || isSkippedPath(path) || underExcluded(path, excluded)) return
        if (!File(path).isFile) return
        val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: path.substringAfterLast('/')
        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
        val kind = mediaKindOf(name, mime) ?: return
        val taken = if (takenIdx >= 0 && !cursor.isNull(takenIdx)) cursor.getLong(takenIdx) else 0L
        val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) * 1000L else 0L
        val folderPath = path.substringBeforeLast('/', "")
        val volume = volumeForPath(path, vols)
        into[path] = MediaEntry(
            path = path,
            fileName = name,
            title = prettyTitle(name),
            folderPath = folderPath,
            folderName = (if (bucketIdx >= 0) cursor.getString(bucketIdx) else null)
                ?: folderPath.substringAfterLast('/'),
            kind = kind,
            volume = volume?.kind ?: VolumeKind.INTERNAL,
            volumeLabel = volume?.label ?: "Internal storage",
            size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L,
            takenAt = if (taken > 0) taken else modified,
            durationMs = if (durationIdx >= 0 && !cursor.isNull(durationIdx)) cursor.getLong(durationIdx) else 0L,
            mime = mime ?: defaultMime(kind),
        )
    }

    private fun walk(
        dir: File,
        volume: VolumeInfo,
        depth: Int,
        excluded: Collection<String>,
        into: MutableMap<String, MediaEntry>,
    ) {
        if (depth > 6 || !dir.isDirectory || isSkipped(dir) || isSkippedPath(dir.absolutePath) || underExcluded(dir.absolutePath, excluded)) return
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            null
        } ?: return
        for (child in children) {
            if (isSkipped(child) || isSkippedPath(child.absolutePath) || underExcluded(child.absolutePath, excluded)) continue
            if (child.isDirectory) {
                walk(child, volume, depth + 1, excluded, into)
                continue
            }
            if (!child.isFile || into.containsKey(child.absolutePath)) continue
            val kind = mediaKindOf(child.name, null) ?: continue
            into[child.absolutePath] = MediaEntry(
                path = child.absolutePath,
                fileName = child.name,
                title = prettyTitle(child.name),
                folderPath = dir.absolutePath,
                folderName = dir.name,
                kind = kind,
                volume = volume.kind,
                volumeLabel = volume.label,
                size = child.length(),
                takenAt = child.lastModified(),
                durationMs = 0L,
                mime = defaultMime(kind),
            )
        }
    }

    private fun underExcluded(path: String, excluded: Collection<String>): Boolean {
        if (excluded.isEmpty()) return false
        for (raw in excluded) {
            val root = raw.trimEnd('/')
            if (root.isEmpty()) continue
            if (path == root || path.startsWith("$root/")) return true
        }
        return false
    }

    private fun isSkippedPath(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase(Locale.US)
        if (name.startsWith(".")) return true
        if (isHiddenMediaPath(path)) return true
        return "/.migaltrash" in path.lowercase(Locale.US)
    }

    private fun volumeForPath(path: String, volumes: List<VolumeInfo>): VolumeInfo? {
        return volumes.filter { path.startsWith(it.root) }.maxByOrNull { it.root.length }
    }

    private fun exifTime(file: File): Long? = try {
        val exif = ExifInterface(file.absolutePath)
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
        raw?.let { parseExif(it) }
    } catch (_: Exception) {
        null
    }

    private fun parseExif(value: String): Long? = try {
        val format = java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
        format.parse(value)?.time
    } catch (_: Exception) {
        null
    }

    private fun isSkipped(file: File): Boolean {
        val name = file.name.lowercase(Locale.US)
        if (name.startsWith(".")) return true
        if (file.isDirectory && name in skipNames) return true
        return false
    }

    private fun kindFor(dir: File, primary: Boolean, removable: Boolean, description: String): VolumeKind {
        if (primary) return VolumeKind.INTERNAL
        val blob = (description + " " + dir.path).lowercase(Locale.US)
        return if (!removable && !blob.contains("usb") && !blob.contains("sd")) {
            VolumeKind.INTERNAL
        } else if (blob.contains("usb") || blob.contains("otg")) {
            VolumeKind.USB
        } else {
            VolumeKind.SD
        }
    }

    private fun info(kind: VolumeKind, label: String, dir: File): VolumeInfo {
        val stat = try {
            StatFs(dir.absolutePath)
        } catch (_: Exception) {
            null
        }
        val nice = when (kind) {
            VolumeKind.INTERNAL -> if (label.isBlank()) "Internal storage" else label
            VolumeKind.SD -> if (label.isBlank()) "SD card" else label
            VolumeKind.USB -> if (label.isBlank()) "USB drive" else label
        }
        return VolumeInfo(
            kind = kind,
            label = nice,
            root = dir.absolutePath,
            totalBytes = stat?.totalBytes ?: 0L,
            freeBytes = stat?.availableBytes ?: 0L,
        )
    }

    fun volumeFor(file: File, volumes: List<VolumeInfo>): VolumeInfo? {
        val path = file.absolutePath
        return volumes
            .filter { path.startsWith(it.root) }
            .maxByOrNull { it.root.length }
    }

    private fun sameRoot(a: String, b: String): Boolean = try {
        File(a).canonicalPath == File(b).canonicalPath
    } catch (_: Exception) {
        a == b
    }

    private fun granted(context: Context, permission: String): Boolean {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun defaultMime(kind: MediaKind): String = when (kind) {
        MediaKind.GIF -> "image/gif"
        MediaKind.PHOTO -> "image/jpeg"
        MediaKind.VIDEO -> "video/mp4"
    }
}
