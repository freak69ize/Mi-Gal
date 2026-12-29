package com.migal.tv

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppRelease(
    val tag: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
)

fun installedVersion(context: Context): String {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    return info.versionName ?: "0"
}

fun releaseIsNewer(remote: String, local: String): Boolean {
    val left = versionParts(remote)
    val right = versionParts(local)
    val count = maxOf(left.size, right.size)
    for (index in 0 until count) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a > b
    }
    return false
}

fun canInstallPackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
}

fun openUnknownSources(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

suspend fun fetchLatestRelease(): AppRelease = withContext(Dispatchers.IO) {
    val text = httpText("https://api.github.com/repos/freak69ize/Mi-Gal/releases/latest")
    val root = JSONObject(text)
    val tag = root.optString("tag_name")
    if (tag.isBlank()) error("No release")
    val assets = root.optJSONArray("assets")
    var apk = ""
    if (assets != null) {
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            apk = asset.optString("browser_download_url")
            if (name.equals("Mi-Gal.apk", ignoreCase = true)) break
        }
    }
    if (apk.isBlank()) error("No APK")
    AppRelease(
        tag = tag,
        title = root.optString("name").ifBlank { tag },
        notes = root.optString("body").trim(),
        apkUrl = apk,
    )
}

suspend fun downloadRelease(context: Context, url: String, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
    val connection = open(url)
    try {
        val total = connection.contentLengthLong
        val dest = File(context.cacheDir, "Mi-Gal-update.apk")
        connection.inputStream.use { input ->
            dest.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                var readTotal = 0L
                var shown = -1
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    readTotal += count
                    val percent = if (total > 0L) ((readTotal * 100) / total).toInt().coerceIn(0, 100) else 0
                    if (percent != shown) {
                        shown = percent
                        withContext(Dispatchers.Main) { onProgress(percent) }
                    }
                }
            }
        }
        if (dest.length() <= 0L) error("Empty download")
        withContext(Dispatchers.Main) { onProgress(100) }
        dest
    } finally {
        connection.disconnect()
    }
}

fun installDownloadedApk(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        clipData = ClipData.newRawUri("Mi-Gal", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val matches = runCatching {
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrDefault(emptyList())
    for (match in matches) {
        context.grantUriPermission(match.activityInfo.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    for (pkg in listOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
    )) {
        runCatching { context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    context.getSharedPreferences("migal", Context.MODE_PRIVATE)
        .edit()
        .putInt("update_from_code", installedVersionCode(context))
        .commit()
    val activity = context.findActivity()
    if (activity != null) {
        activity.startActivity(intent)
    } else {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun deleteInstalledUpdate(context: Context) {
    val prefs = context.getSharedPreferences("migal", Context.MODE_PRIVATE)
    val from = prefs.getInt("update_from_code", -1)
    if (from < 0) return
    if (installedVersionCode(context) > from) {
        File(context.cacheDir, "Mi-Gal-update.apk").delete()
        prefs.edit().remove("update_from_code").commit()
    }
}

private fun installedVersionCode(context: Context): Int {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else {
        @Suppress("DEPRECATION")
        info.versionCode
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun versionParts(raw: String): List<Int> {
    return raw.trim().removePrefix("v").removePrefix("V")
        .split(Regex("[^0-9]+"))
        .filter { it.isNotEmpty() }
        .map { it.toIntOrNull() ?: 0 }
}

private fun httpText(url: String): String {
    val connection = open(url)
    return try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) error("HTTP $code")
        text
    } finally {
        connection.disconnect()
    }
}

private fun open(url: String): HttpURLConnection {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.instanceFollowRedirects = true
    connection.connectTimeout = 20000
    connection.readTimeout = 20000
    connection.setRequestProperty("User-Agent", "Mi-Gal")
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    return connection
}
