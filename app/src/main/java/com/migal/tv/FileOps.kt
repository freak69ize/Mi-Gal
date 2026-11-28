package com.migal.tv

import android.media.MediaScannerConnection
import android.content.Context
import java.io.File

object FileOps {
    const val TRASH_DIR = ".MiGalTrash"

    fun uniqueFile(dir: File, name: String): File {
        if (!File(dir, name).exists()) return File(dir, name)
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 2
        while (true) {
            val candidate = if (index == 2) File(dir, "$stem copy$ext") else File(dir, "$stem copy $index$ext")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    fun copy(src: File, destDir: File): File? {
        if (!src.isFile || !destDir.isDirectory) return null
        val dest = uniqueFile(destDir, src.name)
        return try {
            src.copyTo(dest, overwrite = false)
            dest
        } catch (_: Exception) {
            dest.delete()
            null
        }
    }

    fun move(src: File, destDir: File): File? {
        if (!src.isFile || !destDir.isDirectory) return null
        val dest = uniqueFile(destDir, src.name)
        if (src.renameTo(dest)) return dest
        val copied = copy(src, destDir) ?: return null
        if (!src.delete()) return copied
        return copied
    }

    fun mkdir(parent: File, rawName: String): File? {
        val name = rawName.trim().replace('/', ' ').replace('\\', ' ').take(40)
        if (name.isEmpty() || !parent.isDirectory) return null
        val dir = File(parent, name)
        if (dir.exists()) return null
        return if (dir.mkdirs() || dir.isDirectory) dir else null
    }

    fun moveToTrash(src: File, volumeRoot: File): File? {
        val trash = File(volumeRoot, TRASH_DIR)
        if (!trash.exists() && !trash.mkdirs()) return null
        return move(src, trash)
    }

    fun restore(trashFile: File, original: File): Boolean {
        original.parentFile?.mkdirs()
        if (trashFile.renameTo(original)) return true
        return try {
            trashFile.copyTo(original, overwrite = false)
            trashFile.delete()
            original.isFile
        } catch (_: Exception) {
            false
        }
    }

    fun deleteForever(file: File): Boolean = !file.exists() || file.delete()

    fun scan(context: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
    }
}
