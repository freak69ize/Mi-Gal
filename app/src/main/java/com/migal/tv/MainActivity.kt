package com.migal.tv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import com.migal.tv.ui.GalleryScreen
import com.migal.tv.ui.MiGalTheme

class MainActivity : ComponentActivity() {
    private val vm: GalleryViewModel by lazy {
        ViewModelProvider(this)[GalleryViewModel::class.java]
    }

    private val runtimePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        vm.refresh()
        val granted = result.values.any { it }
        if (granted && needsAllFilesScreen()) {
            openStorageSettings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MiGalTheme {
                GalleryScreen(vm = vm, onAllow = { requestAccess() })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }

    private fun requestAccess() {
        val missing = missingRuntimePermissions()
        if (missing.isNotEmpty()) {
            runtimePermissions.launch(missing)
            return
        }
        if (needsAllFilesScreen()) {
            if (!openStorageSettings()) {
                vm.report("Photo access is on. This TV has no All files screen, so Mi-Gal will use the photos permission.")
            }
        }
        vm.refresh()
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

    private fun needsAllFilesScreen(): Boolean {
        return Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()
    }

    private fun openStorageSettings(): Boolean {
        val tv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
        val intents = ArrayList<Intent>()
        if (!tv && Build.VERSION.SDK_INT >= 30) {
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
