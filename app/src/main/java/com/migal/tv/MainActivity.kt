package com.migal.tv

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.migal.tv.ui.GalleryScreen
import com.migal.tv.ui.LaunchSplash
import com.migal.tv.ui.MiGalTheme
import com.migal.tv.ui.loadSplashPoster

class MainActivity : ComponentActivity() {
    private var playSplash by mutableStateOf(true)
    private val vm: GalleryViewModel by lazy {
        ViewModelProvider(this)[GalleryViewModel::class.java]
    }

    private val runtimePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        vm.refresh()
        if (!Scanner.hasAccess(this) && result.values.none { it }) {
            // The system dialog never appeared. Open the app page instead.
            if (openStorageSettings()) {
                vm.report("Leave All files access on, then press Back.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deleteInstalledUpdate(this)
        if (savedInstanceState != null) playSplash = false
        val openingSplash = if (playSplash) {
            getSharedPreferences("migal", MODE_PRIVATE).getString("splash_path", "").orEmpty()
        } else {
            ""
        }
        val poster = if (openingSplash.isNotEmpty()) loadSplashPoster(this, openingSplash) else null
        if (poster != null) window.setBackgroundDrawable(BitmapDrawable(resources, poster))
        setContent {
            var showLaunchSplash by remember { mutableStateOf(openingSplash.isNotEmpty()) }
            if (showLaunchSplash) {
                LaunchSplash(
                    path = openingSplash,
                    poster = poster,
                    onFinished = {
                        window.setBackgroundDrawable(ColorDrawable(0xFF0B0D11.toInt()))
                        showLaunchSplash = false
                    },
                    onExit = { finishAndRemoveTask() },
                )
            } else {
                MiGalTheme {
                    GalleryScreen(
                        vm = vm,
                        onAllow = { requestAccess() },
                        onPickFolder = { launchFolderPicker() },
                        onPickSplash = { launchMix(PickKind.SPLASH) },
                        onPickBackground = { launchMix(PickKind.BACKGROUND) },
                        onPickCover = { key -> launchMix(PickKind.COVER, key) },
                        playSplash = false,
                    )
                }
            }
        }
    }

    private enum class PickKind { SPLASH, BACKGROUND, COVER }

    private var pickKind = PickKind.SPLASH
    private var coverKey = ""

    private val folderPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        vm.excludeFromUri(uri)
    }

    private fun preferredExplorer(): Pair<String, String> {
        val settings = vm.state.value.library.settings
        return settings.explorerPackage to settings.explorerLabel
    }

    private fun launchFolderPicker() {
        val (pkg, label) = preferredExplorer()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            if (pkg.isNotBlank() && pkg != "system") setPackage(pkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            folderPicker.launch(intent)
        } catch (_: Exception) {
            vm.report(
                if (pkg.isNotBlank() && pkg != "system") "Couldn't open $label" else "Couldn't open the folder picker",
            )
        }
    }

    private val picked = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        when (pickKind) {
            PickKind.SPLASH -> vm.importSplash(uri)
            PickKind.BACKGROUND -> vm.importHomeBackground(uri)
            PickKind.COVER -> vm.importCover(coverKey, uri)
        }
    }

    private fun launchMix(kind: PickKind, key: String = "") {
        pickKind = kind
        coverKey = key
        val (pkg, label) = preferredExplorer()
        val packages = when {
            pkg == "system" -> listOf("")
            pkg.isNotBlank() -> listOf(pkg)
            else -> listOf("com.mixplorer.silver", "com.mixplorer")
        }
        for (target in packages) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                if (target.isNotEmpty()) setPackage(target)
                if (kind == PickKind.SPLASH || kind == PickKind.BACKGROUND) {
                    setType("*/*")
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "image/gif", "video/mp4", "video/*"))
                } else {
                    setType("image/*")
                }
                addCategory(Intent.CATEGORY_OPENABLE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            try {
                picked.launch(intent)
                return
            } catch (_: Exception) {
            }
        }
        for (target in packages) {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                if (target.isNotEmpty()) setPackage(target)
                if (kind == PickKind.SPLASH || kind == PickKind.BACKGROUND) {
                    setType("*/*")
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "image/gif", "video/mp4", "video/*"))
                } else {
                    setType("image/*")
                }
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            try {
                picked.launch(intent)
                return
            } catch (_: Exception) {
            }
        }
        vm.report(
            when {
                pkg == "system" -> "Couldn't open the file picker"
                pkg.isNotBlank() -> "Couldn't open $label"
                else -> "Couldn't open MiXplorer pro"
            },
        )
    }

    override fun onResume() {
        super.onResume()
        if (Scanner.hasAccess(this)) vm.noteAccess()
        vm.refresh()
    }

    private fun requestAccess() {
        vm.noteAccess()
        if (Scanner.hasAccess(this)) {
            vm.report("Access is on")
            vm.refresh()
            return
        }
        // On a TV the photo permission popup usually never shows, so Allow looked dead.
        if (!isTelevision()) {
            val missing = missingRuntimePermissions()
            if (missing.isNotEmpty()) {
                try {
                    runtimePermissions.launch(missing)
                    return
                } catch (_: Exception) {
                }
            }
        }
        if (openStorageSettings()) {
            vm.report("Leave All files access on, then press Back.")
        } else {
            vm.report("Couldn't open Settings from here.")
            vm.refresh()
        }
    }

    private fun isTelevision(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        return mode == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
    }

    private fun missingRuntimePermissions(): Array<String> {
        val names = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return names
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            .toTypedArray()
    }

    private fun openStorageSettings(): Boolean {
        val intents = ArrayList<Intent>()
        if (!isTelevision() && Build.VERSION.SDK_INT >= 30) {
            intents += Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            intents += Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        intents += Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
        )
        for (intent in intents) {
            try {
                startActivity(intent)
                return true
            } catch (_: Exception) {
                // This settings screen is not on this device. Try the next one.
            }
        }
        return false
    }
}

internal data class FileExplorer(val packageName: String, val label: String)

internal fun installedFileExplorers(context: Context): List<FileExplorer> {
    val manager = context.packageManager
    val skip = setOf(
        context.packageName,
        "com.android.documentsui",
        "com.google.android.documentsui",
    )
    val found = LinkedHashMap<String, String>()
    val probes = listOf(
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        },
        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),
        Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        },
    )
    for (probe in probes) {
        val matches = if (Build.VERSION.SDK_INT >= 33) {
            manager.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.queryIntentActivities(probe, PackageManager.MATCH_ALL)
        }
        for (info in matches) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg in skip) continue
            found.putIfAbsent(pkg, info.loadLabel(manager).toString())
        }
    }
    return found.map { FileExplorer(it.key, it.value) }.sortedBy { it.label.lowercase() }
}
