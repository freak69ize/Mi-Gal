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
        themeHue = prefs.getInt("theme_hue", 0),
        sidebarColor = prefs.getString("sidebar_color", "") ?: "",
        sidebarShade = prefs.getInt("sidebar_shade", 0),
        sidebarHue = prefs.getInt("sidebar_hue", 0),
        sidebarAlpha = prefs.getInt("sidebar_alpha", 70),
        pageLevel = prefs.getInt("page_level", 0),
        pageHue = prefs.getInt("page_hue", 0),
        excludedFolders = readStringList("excluded_folders"),
        splashPath = prefs.getString("splash_path", "") ?: "",
        homeBackground = prefs.getString("home_bg", "") ?: "",
        covers = readMap("covers"),
        explorerPackage = prefs.getString("explorer_package", "") ?: "",
        explorerLabel = prefs.getString("explorer_label", "") ?: "",
        screensaverFolder = prefs.getString("screensaver_folder", "") ?: "",
        screensaverSpeed = prefs.getFloat("screensaver_speed", 0f),
        screensaverFavorites = prefs.getBoolean("screensaver_favorites", false),
        clockCorner = prefs.getString("clock_corner", "upper-left") ?: "upper-left",
        weatherCorner = prefs.getString("weather_corner", "upper-right") ?: "upper-right",
        weatherMode = prefs.getString("weather_mode", "current") ?: "current",
        weatherCity = prefs.getString("weather_city", "") ?: "",
        weatherKey = prefs.getString("weather_key", "") ?: "",
    )

    fun saveSettings(settings: Settings) {
        prefs.edit()
            .putBoolean("group_faces", settings.groupFaces)
            .putBoolean("charging_only", settings.onlyWhileCharging)
            .putBoolean("loop", settings.loopVideos)
            .putString("theme_color", settings.themeColor)
            .putInt("theme_shade", settings.themeShade)
            .putInt("theme_hue", settings.themeHue)
            .putString("sidebar_color", settings.sidebarColor)
            .putInt("sidebar_shade", settings.sidebarShade)
            .putInt("sidebar_hue", settings.sidebarHue)
            .putInt("sidebar_alpha", settings.sidebarAlpha)
            .putInt("page_level", settings.pageLevel)
            .putInt("page_hue", settings.pageHue)
            .putString("excluded_folders", JSONArray(settings.excludedFolders).toString())
            .putString("splash_path", settings.splashPath)
            .putString("home_bg", settings.homeBackground)
            .putString("covers", JSONObject(settings.covers).toString())
            .putString("explorer_package", settings.explorerPackage)
            .putString("explorer_label", settings.explorerLabel)
            .putString("screensaver_folder", settings.screensaverFolder)
            .putFloat("screensaver_speed", settings.screensaverSpeed)
            .putBoolean("screensaver_favorites", settings.screensaverFavorites)
            .putString("clock_corner", settings.clockCorner)
            .putString("weather_corner", settings.weatherCorner)
            .putString("weather_mode", settings.weatherMode)
            .putString("weather_city", settings.weatherCity)
            .putString("weather_key", settings.weatherKey)
            .commit()
    }

    fun accessRemembered(): Boolean = prefs.getBoolean("access_ok", false)

    fun rememberAccess() {
        if (!accessRemembered()) prefs.edit().putBoolean("access_ok", true).apply()
    }

    fun quickLibrary(): Library? {
        val savedSettings = settings()
        val catalog = readCatalog()
        val remembered = accessRemembered()
        if (!remembered && catalog == null) return null
        if (catalog != null) rememberAccess()
        return Library(
            entries = catalog?.first ?: emptyList(),
            volumes = catalog?.second ?: emptyList(),
            trash = trash(),
            favorites = favorites(),
            people = emptyList(),
            settings = savedSettings,
            accessGranted = true,
            scanning = true,
        )
    }

    fun saveCatalog(entries: List<MediaEntry>, volumes: List<VolumeInfo>) {
        val entryArray = JSONArray()
        for (entry in entries) {
            entryArray.put(
                JSONObject()
                    .put("path", entry.path)
                    .put("fileName", entry.fileName)
                    .put("title", entry.title)
                    .put("folderPath", entry.folderPath)
                    .put("folderName", entry.folderName)
                    .put("kind", entry.kind.name)
                    .put("volume", entry.volume.name)
                    .put("volumeLabel", entry.volumeLabel)
                    .put("size", entry.size)
                    .put("takenAt", entry.takenAt)
                    .put("durationMs", entry.durationMs)
                    .put("mime", entry.mime),
            )
        }
        val volumeArray = JSONArray()
        for (volume in volumes) {
            volumeArray.put(
                JSONObject()
                    .put("kind", volume.kind.name)
                    .put("label", volume.label)
                    .put("root", volume.root)
                    .put("totalBytes", volume.totalBytes)
                    .put("freeBytes", volume.freeBytes),
            )
        }
        write("catalog.json", JSONObject().put("entries", entryArray).put("volumes", volumeArray).toString())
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

    private fun readMap(key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val value = obj.optString(name)
                    if (value.isNotEmpty()) put(name, value)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun readStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readCatalog(): Pair<List<MediaEntry>, List<VolumeInfo>>? {
        val root = readObject("catalog.json") ?: return null
        val entryArray = root.optJSONArray("entries") ?: JSONArray()
        val entries = ArrayList<MediaEntry>(entryArray.length())
        for (i in 0 until entryArray.length()) {
            val obj = entryArray.optJSONObject(i) ?: continue
            val path = obj.optString("path")
            if (path.isEmpty()) continue
            val kind = runCatching { MediaKind.valueOf(obj.optString("kind")) }.getOrNull() ?: continue
            val volume = runCatching { VolumeKind.valueOf(obj.optString("volume")) }.getOrNull() ?: VolumeKind.INTERNAL
            entries.add(
                MediaEntry(
                    path = path,
                    fileName = obj.optString("fileName"),
                    title = obj.optString("title"),
                    folderPath = obj.optString("folderPath"),
                    folderName = obj.optString("folderName"),
                    kind = kind,
                    volume = volume,
                    volumeLabel = obj.optString("volumeLabel"),
                    size = obj.optLong("size"),
                    takenAt = obj.optLong("takenAt"),
                    durationMs = obj.optLong("durationMs"),
                    mime = obj.optString("mime"),
                ),
            )
        }
        val volumeArray = root.optJSONArray("volumes") ?: JSONArray()
        val volumes = ArrayList<VolumeInfo>(volumeArray.length())
        for (i in 0 until volumeArray.length()) {
            val obj = volumeArray.optJSONObject(i) ?: continue
            val rootPath = obj.optString("root")
            if (rootPath.isEmpty()) continue
            val kind = runCatching { VolumeKind.valueOf(obj.optString("kind")) }.getOrNull() ?: continue
            volumes.add(
                VolumeInfo(
                    kind = kind,
                    label = obj.optString("label"),
                    root = rootPath,
                    totalBytes = obj.optLong("totalBytes"),
                    freeBytes = obj.optLong("freeBytes"),
                ),
            )
        }
        if (entries.isEmpty() && volumes.isEmpty()) return null
        return entries to volumes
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
