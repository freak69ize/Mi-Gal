package com.migal.tv.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.migal.tv.Trashed

data class ShareTarget(val label: String, val packageName: String, val className: String)

fun shareTargets(context: Context, uri: Uri, mime: String): List<ShareTarget> {
    val send = Intent(Intent.ACTION_SEND).apply {
        setType(mime)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val attach = Intent(Intent.ACTION_ATTACH_DATA).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        setDataAndType(uri, mime)
        putExtra("mimeType", mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return (resolveTargets(context, send) + resolveTargets(context, attach))
        .distinctBy { it.packageName + it.className }
        .sortedBy { it.label.lowercase() }
}

private fun resolveTargets(context: Context, intent: Intent): List<ShareTarget> {
    val manager = context.packageManager
    val resolved = if (Build.VERSION.SDK_INT >= 33) {
        manager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        manager.queryIntentActivities(intent, 0)
    }
    return resolved
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            ShareTarget(
                label = it.loadLabel(manager).toString(),
                packageName = it.activityInfo.packageName,
                className = it.activityInfo.name,
            )
        }
}

fun sendShare(context: Context, uri: Uri, mime: String, target: ShareTarget) {
    val wallpaper = target.packageName == "com.spocky.projengmenu" ||
        target.label.contains("wallpaper", ignoreCase = true)
    if (wallpaper) {
        sendWallpaper(context, uri, mime)
        return
    }
    context.startActivity(
        Intent(Intent.ACTION_SEND).apply {
            setType(mime)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setComponent(ComponentName(target.packageName, target.className))
            setClipData(ClipData.newUri(context.contentResolver, "media", uri))
        },
    )
}

private const val PROJECTIVY = "com.spocky.projengmenu"
private const val SET_BACKGROUND = "com.spocky.projengmenu.ui.launcherActivities.SetBackgroundActivity"

private fun sendWallpaper(context: Context, source: Uri, mime: String) {
    val mimeType = mime.ifBlank { "image/*" }
    val shared = copyForShare(context, source, mimeType) ?: source
    grantRead(context, PROJECTIVY, shared)
    val clip = ClipData.newUri(context.contentResolver, "wallpaper", shared)
    val direct = Intent(Intent.ACTION_VIEW).apply {
        setComponent(ComponentName(PROJECTIVY, SET_BACKGROUND))
        setDataAndType(shared, mimeType)
        putExtra("uri", shared.toString())
        setClipData(clip)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(direct)
        return
    } catch (_: ActivityNotFoundException) {
    } catch (_: SecurityException) {
    }
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(shared, mimeType)
        putExtra("uri", shared.toString())
        setClipData(ClipData.newUri(context.contentResolver, "wallpaper", shared))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(chooserFor(view))
        return
    } catch (_: ActivityNotFoundException) {
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        setType(mimeType)
        putExtra(Intent.EXTRA_STREAM, shared)
        putExtra("uri", shared.toString())
        setClipData(ClipData.newUri(context.contentResolver, "wallpaper", shared))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(chooserFor(send))
}

private fun chooserFor(intent: Intent): Intent {
    return Intent.createChooser(intent, "Set as user wallpaper").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData?.let { setClipData(it) }
    }
}

private fun copyForShare(context: Context, source: Uri, mime: String): Uri? {
    val dest = File(context.cacheDir, "migal-wallpaper.${extensionFor(source, mime)}")
    val copied = runCatching {
        context.contentResolver.openInputStream(source)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } != null && dest.isFile && dest.length() > 0L
    }.getOrDefault(false)
    if (!copied) return null
    return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", dest)
}

private fun grantRead(context: Context, packageName: String, uri: Uri) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    try {
        context.grantUriPermission(packageName, uri, flags)
    } catch (_: SecurityException) {
        runCatching { context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
}

private fun extensionFor(source: Uri, mime: String): String {
    val fromPath = source.lastPathSegment
        ?.substringAfterLast('.', "")
        ?.substringBefore('?')
        ?.lowercase()
        .orEmpty()
    if (fromPath.length in 2..5 && fromPath.all { it.isLetterOrDigit() }) return fromPath
    return when {
        mime.contains("gif") -> "gif"
        mime.contains("png") -> "png"
        mime.contains("webp") -> "webp"
        mime.contains("mp4") -> "mp4"
        mime.contains("matroska") || mime.contains("mkv") -> "mkv"
        mime.contains("webm") -> "webm"
        mime.contains("quicktime") -> "mov"
        mime.contains("avi") -> "avi"
        mime.startsWith("video/") -> "mp4"
        else -> "jpg"
    }
}

@Composable
fun ScrimDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x9E000000))
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(min = 280.dp, max = 480.dp)
                    .background(SurfaceInk, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
fun PurgeDialog(items: List<Trashed>, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
    val title = if (items.size == 1) "Delete forever?" else "Empty trash?"
    val body = if (items.size == 1) {
        "“${items.first().title}” will be removed from ${items.first().volumeLabel}. This cannot be undone."
    } else {
        "${items.size} files will be removed from internal storage, SD, and USB. This cannot be undone."
    }
    ScrimDialog(onDismiss = onCancel) {
        Text(title, color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp)
        Text(body, color = Muted, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("Cancel", onCancel, filled = false, requester = cancel)
            TvButton("Delete forever", onConfirm, danger = true)
        }
    }
}

@Composable
fun ShareDialog(
    title: String,
    targets: List<ShareTarget>,
    onPick: (ShareTarget) -> Unit,
    onClose: () -> Unit,
) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    ScrimDialog(onDismiss = onClose) {
        Text("Share", color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp)
        Text(title, color = Muted, fontSize = 14.sp, maxLines = 1)
        if (targets.isEmpty()) {
            Text("No other app on this device can receive this file.", color = Paper, fontSize = 15.sp)
        } else {
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                targets.forEach { target ->
                    TvButton(target.label, { onPick(target) }, filled = false, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        TvButton("Close", onClose, filled = false, requester = close)
    }
}

@Composable
fun PickDialog(
    move: Boolean,
    folders: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    onNewFolder: () -> Unit,
    onClose: () -> Unit,
) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    ScrimDialog(onDismiss = onClose) {
        Text(
            if (move) "Move" else "Copy",
            color = Paper,
            fontFamily = FontFamily.Serif,
            fontSize = 26.sp,
        )
        if (folders.isEmpty()) {
            Text("No folders found on internal storage or SD card / USB.", color = Paper, fontSize = 15.sp)
        } else {
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                folders.forEach { (path, label) ->
                    TvButton(label, { onPick(path) }, filled = false, modifier = Modifier.fillMaxWidth())
                }
            }
            TvButton("New folder", onNewFolder, filled = true)
        }
        TvButton("Close", onClose, filled = false, requester = close)
    }
}

@Composable
fun FileActionsDialog(
    title: String,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    ScrimDialog(onDismiss = onClose) {
        Text(title, color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp, maxLines = 1)
        TvButton("Delete", onDelete, filled = false, modifier = Modifier.fillMaxWidth())
        TvButton("Move", onMove, filled = false, modifier = Modifier.fillMaxWidth())
        TvButton("Copy", onCopy, filled = false, modifier = Modifier.fillMaxWidth())
        TvButton("Share", onShare, filled = false, modifier = Modifier.fillMaxWidth())
        TvButton("Close", onClose, filled = false, requester = first)
    }
}

@Composable
fun DeleteFolderDialog(
    name: String,
    onDelete: () -> Unit,
    onScreensaver: () -> Unit,
    onClose: () -> Unit,
) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
    ScrimDialog(onDismiss = onClose) {
        Text("Delete folder", color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp)
        Text("“$name” will be deleted from the device.", color = Muted, fontSize = 15.sp)
        TvButton("Set Screensaver", onScreensaver, filled = false, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("Cancel", onClose, filled = false, requester = cancel)
            TvButton("Delete", onDelete, danger = true)
        }
    }
}

@Composable
fun ConfirmFolderDialog(name: String, onYes: () -> Unit, onNo: () -> Unit) {
    val no = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { no.requestFocus() } }
    ScrimDialog(onDismiss = onNo) {
        Text("Are you sure?", color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp)
        Text("“$name” and everything inside it will be removed.", color = Muted, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("No", onNo, filled = false, requester = no)
            TvButton("Yes", onYes, danger = true)
        }
    }
}

@Composable
fun FolderDialog(onCreate: (String) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    ScrimDialog(onDismiss = onClose) {
        Text("New folder", color = Paper, fontFamily = FontFamily.Serif, fontSize = 26.sp)
        Text("Created in the folder you are using.", color = Muted, fontSize = 14.sp)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            singleLine = true,
            label = { Text("Folder name") },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field),
            colors = fieldColors(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("Cancel", onClose, filled = false)
            TvButton("Create", { onCreate(name.trim()) })
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Paper,
    unfocusedTextColor = Paper,
    focusedBorderColor = LocalAccent.current,
    unfocusedBorderColor = Line,
    cursorColor = LocalAccent.current,
    focusedLabelColor = LocalAccent.current,
    unfocusedLabelColor = Muted,
)
