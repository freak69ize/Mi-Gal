package com.migal.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class LibraryStore(context: Context) {
    private val prefs = context.getSharedPreferences("migal", Context.MODE_PRIVATE)
    private val dir = context.filesDir

    fun settings(): Settings = Settings(
        groupFaces = prefs.getBoolean("group_faces", true),
        onlyWhileCharging = prefs.getBoolean("charging_only", true),
        loopVideos = prefs.getBoolean("loop", true),
        themeColor = prefs.getString("theme_color", "orange") ?: "orange",
        themeShade = prefs.getInt("theme_shade", 0),
    )

    fun saveSettings(settings: Settings) {
        prefs.edit()
            .putBoolean("group_faces", settings.groupFaces)
            .putBoolean("charging_only", settings.onlyWhileCharging)
            .putBoolean("loop", settings.loopVideos)
            .putString("theme_color", settings.themeColor)
            .putInt("theme_shade", settings.themeShade)
            .apply()
    }

    fun faceStatus(): String = prefs.getString("face_status", "Not indexed yet") ?: "Not indexed yet"

    fun setFaceStatus(text: String) {
        prefs.edit().putString("face_status", text).apply()
    }

    fun favorites(): Set<String> {
        val array = readArray("favorites.json") ?: return emptySet()
        return buildSet {
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    fun saveFavorites(paths: Set<String>) {
        val array = JSONArray()
        paths.forEach { array.put(it) }
        write("favorites.json", array.toString())
    }

    fun trash(): List<Trashed> {
        val array = readArray("trash.json") ?: return emptyList()
        val items = ArrayList<Trashed>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val trashPath = obj.optString("trashPath")
            if (trashPath.isEmpty() || !File(trashPath).isFile) continue
            val kind = runCatching { MediaKind.valueOf(obj.optString("kind")) }.getOrNull() ?: continue
            val volume = runCatching { VolumeKind.valueOf(obj.optString("volume")) }.getOrNull() ?: VolumeKind.INTERNAL
            items.add(
                Trashed(
                    originalPath = obj.optString("originalPath"),
                    trashPath = trashPath,
                    fileName = obj.optString("fileName"),
                    title = obj.optString("title"),
                    kind = kind,
                    volume = volume,
                    volumeLabel = obj.optString("volumeLabel"),
                    size = obj.optLong("size"),
                    takenAt = obj.optLong("takenAt"),
                    deletedAt = obj.optLong("deletedAt"),
                    mime = obj.optString("mime"),
                ),
            )
        }
        return items
    }

    fun saveTrash(items: List<Trashed>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("originalPath", item.originalPath)
                    .put("trashPath", item.trashPath)
                    .put("fileName", item.fileName)
                    .put("title", item.title)
                    .put("kind", item.kind.name)
                    .put("volume", item.volume.name)
                    .put("volumeLabel", item.volumeLabel)
                    .put("size", item.size)
                    .put("takenAt", item.takenAt)
                    .put("deletedAt", item.deletedAt)
                    .put("mime", item.mime),
            )
        }
        write("trash.json", array.toString())
    }

    fun people(): List<PersonGroup> {
        val root = readObject("faces.json") ?: return emptyList()
        val array = root.optJSONArray("people") ?: return emptyList()
        val people = ArrayList<PersonGroup>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val pathsJson = obj.optJSONArray("paths") ?: JSONArray()
            val paths = buildList {
                for (p in 0 until pathsJson.length()) {
                    val path = pathsJson.optString(p)
                    if (path.isNotEmpty() && File(path).isFile) add(path)
                }
            }
            if (paths.isEmpty()) continue
            val cover = obj.optString("cover").ifEmpty { paths.first() }
            people.add(
                PersonGroup(
                    id = obj.optString("id"),
                    name = obj.optString("name").ifEmpty { "Person ${i + 1}" },
                    coverPath = if (File(cover).isFile) cover else paths.first(),
                    paths = paths,
                ),
            )
        }
        return people
    }

    private fun readArray(name: String): JSONArray? = try {
        val file = File(dir, name)
        if (!file.isFile) null else JSONArray(file.readText())
    } catch (_: Exception) {
        null
    }

    private fun readObject(name: String): JSONObject? = try {
        val file = File(dir, name)
        if (!file.isFile) null else JSONObject(file.readText())
    } catch (_: Exception) {
        null
    }

    private fun write(name: String, text: String) {
        File(dir, name).writeText(text)
    }
}
