package com.migal.tv.ui

import android.app.Activity
import android.util.Log
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.migal.tv.AppRelease
import com.migal.tv.canInstallPackages
import com.migal.tv.downloadRelease
import com.migal.tv.fetchLatestRelease
import com.migal.tv.installDownloadedApk
import com.migal.tv.installedFileExplorers
import com.migal.tv.installedVersion
import com.migal.tv.openUnknownSources
import com.migal.tv.releaseIsNewer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusRequester.Companion.Cancel
import androidx.compose.ui.focus.FocusRequester.Companion.Default
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import java.io.File
import com.migal.tv.GalleryViewModel
import com.migal.tv.Library
import com.migal.tv.MediaEntry
import com.migal.tv.MediaKind
import com.migal.tv.Screen
import com.migal.tv.Settings
import com.migal.tv.Tile
import com.migal.tv.Trashed
import com.migal.tv.VolumeKind
import com.migal.tv.formatBytes
import com.migal.tv.screenTitle
import com.migal.tv.sdFolders
import com.migal.tv.sdParent
import com.migal.tv.startScreensaver
import com.migal.tv.tilesFor
import com.migal.tv.visibleLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface GalleryDialog {
    data class Purge(val items: List<Trashed>) : GalleryDialog
    data class Share(val path: String, val mime: String, val title: String) : GalleryDialog
    data class Pick(val entry: MediaEntry, val move: Boolean) : GalleryDialog
    data class MakeFolder(val parent: String, val resume: GalleryDialog?) : GalleryDialog
    data class FileMenu(val entry: MediaEntry) : GalleryDialog
    data class FolderDelete(val path: String, val name: String) : GalleryDialog
    data class FolderConfirm(val path: String, val name: String) : GalleryDialog
}

@Composable
fun LaunchSplash(path: String, poster: Bitmap?, onFinished: () -> Unit, onExit: () -> Unit) {
    val splashFocus = remember { FocusRequester() }
    val lower = path.lowercase()
    val video = lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".mov")
    val gif = lower.endsWith(".gif")
    LaunchedEffect(path) {
        delay(5000)
        onFinished()
    }
    LaunchedEffect(Unit) { runCatching { splashFocus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(splashFocus)
            .clickable(onClick = onFinished)
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onExit()
                } else {
                    onFinished()
                }
                true
            },
    ) {
        if (poster != null) {
            Image(
                bitmap = poster.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (video) {
            SplashVideo(path, Modifier.fillMaxSize())
        } else if (gif || poster == null) {
            SplashMedia(path, Modifier.fillMaxSize())
        }
    }
}

fun loadSplashPoster(context: android.content.Context, path: String): Bitmap? {
    val source = File(path)
    if (!source.isFile) return null
    val token = "${source.absolutePath}:${source.lastModified()}:${source.length()}"
    val cache = File(context.cacheDir, "splash-poster.jpg")
    val stamp = File(context.cacheDir, "splash-poster.txt")
    if (cache.isFile && stamp.isFile && stamp.readText() == token) {
        BitmapFactory.decodeFile(cache.absolutePath)?.let { return it }
    }
    val decoded = decodeSplashFrame(path) ?: return null
    runCatching {
        cache.outputStream().use { decoded.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        stamp.writeText(token)
    }
    return decoded
}

private fun decodeSplashFrame(path: String): Bitmap? {
    val lower = path.lowercase()
    val video = lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".mov")
    if (video) {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 720)
            } else {
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (sample < 32 && (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1920)) {
        sample *= 2
    }
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}

@Composable
private fun SplashVideo(path: String, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            TextureView(viewContext).apply {
                alpha = 0f
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                        val player = MediaPlayer()
                        tag = player
                        runCatching {
                            player.setDataSource(path)
                            player.setSurface(Surface(surface))
                            player.isLooping = true
                            player.setOnPreparedListener { it.start() }
                            player.setOnInfoListener { _, what, _ ->
                                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) alpha = 1f
                                false
                            }
                            player.prepareAsync()
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                        (tag as? MediaPlayer)?.release()
                        tag = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) = Unit
                }
            }
        },
        onRelease = { view -> (view.tag as? MediaPlayer)?.release() },
    )
}

@Composable
fun GalleryScreen(
    vm: GalleryViewModel,
    onAllow: () -> Unit,
    onPickFolder: () -> Unit,
    onPickSplash: () -> Unit,
    onPickBackground: () -> Unit,
    onPickCover: (String) -> Unit,
    playSplash: Boolean = true,
) {
    val ui by vm.state.collectAsState()
    val library = ui.library
    val context = LocalContext.current
    val openingSplash = remember {
        context.getSharedPreferences("migal", android.content.Context.MODE_PRIVATE)
            .getString("splash_path", "")
            .orEmpty()
    }
    var screen by remember { mutableStateOf<Screen>(Screen.Photos) }
    val stack = remember { mutableStateListOf<Screen>() }
    var pageFade by remember { mutableStateOf(0) }
    var viewerFade by remember { mutableStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val menuFocus = remember { FocusRequester() }
    var dismissedGate by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<OpenMedia?>(null) }
    var infoOpen by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<GalleryDialog?>(null) }
    val gridState = rememberLazyGridState()
    val firstFocus = remember { FocusRequester() }
    val returnFocus = remember { FocusRequester() }
    var focusedTile by remember { mutableStateOf<String?>(null) }
    var restoreGrid by remember { mutableStateOf(false) }
    val settingsFocus = remember { FocusRequester() }
    val visible = remember(
        library.entries,
        library.people,
        library.volumes,
        library.favorites,
        library.trash,
        library.settings,
        library.accessGranted,
        library.scanning,
    ) { visibleLibrary(library) }
    var cachedPhotos by remember { mutableStateOf<List<Tile>>(emptyList()) }
    var cachedInternal by remember { mutableStateOf<List<Tile>>(emptyList()) }
    var cachedRemovable by remember { mutableStateOf<List<Tile>>(emptyList()) }
    var storageReady by remember { mutableStateOf(false) }
    LaunchedEffect(visible.entries, visible.volumes, visible.settings.covers, visible.people) {
        val snapshot = visible
        val photos = withContext(Dispatchers.Default) { tilesFor(snapshot, Screen.Photos) }
        val internal = withContext(Dispatchers.Default) { tilesFor(snapshot, Screen.Storage(false)) }
        val removable = withContext(Dispatchers.Default) { tilesFor(snapshot, Screen.Storage(true)) }
        cachedPhotos = photos
        cachedInternal = internal
        cachedRemovable = removable
        storageReady = true
    }
    val current = screen
    val tiles = remember(
        current,
        cachedPhotos,
        cachedInternal,
        cachedRemovable,
        storageReady,
        visible.entries,
        visible.favorites,
        visible.trash,
        visible.people,
        visible.settings,
        visible.volumes,
    ) {
        when (current) {
            Screen.Photos -> if (cachedPhotos.isNotEmpty() || storageReady) cachedPhotos else tilesFor(visible, current)
            is Screen.Storage -> {
                val cached = if (current.removable) cachedRemovable else cachedInternal
                if (cached.isNotEmpty() || storageReady) cached else tilesFor(visible, current)
            }
            else -> tilesFor(visible, current)
        }
    }
    val gate = !library.accessGranted && !dismissedGate

    LaunchedEffect(ui.message) {
        val current = ui.message ?: return@LaunchedEffect
        delay(2800)
        if (vm.state.value.message == current) vm.consumeMessage()
    }

    LaunchedEffect(screen) {
        gridState.scrollToItem(0)
        if (!gate && viewer == null && dialog == null && !settingsOpen && tiles.isNotEmpty()) {
            delay(80)
            runCatching { firstFocus.requestFocus() }
        }
    }

    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            delay(160)
            runCatching { settingsFocus.requestFocus() }
        }
    }

    LaunchedEffect(restoreGrid) {
        if (!restoreGrid) return@LaunchedEffect
        val key = focusedTile
        val index = if (key == null) -1 else tiles.indexOfFirst { it.key == key }
        if (index >= 0) {
            gridState.scrollToItem(index)
            delay(80)
            runCatching { returnFocus.requestFocus() }
        }
        restoreGrid = false
    }

    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            delay(80)
            runCatching { menuFocus.requestFocus() }
        } else if (screen == Screen.Photos && viewer == null && dialog == null && !settingsOpen) {
            delay(80)
            runCatching { firstFocus.requestFocus() }
        }
    }

    fun push(next: Screen) {
        stack.add(screen)
        screen = next
        pageFade += 1
    }

    fun pop() {
        screen = if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else Screen.Photos
        pageFade += 1
    }

    fun section(target: Screen, active: Boolean) {
        settingsOpen = false
        if (active) {
            stack.clear()
            screen = Screen.Photos
        } else {
            stack.clear()
            screen = target
        }
    }

    val activity = context as? Activity

    fun closeViewer() {
        viewer = null
        infoOpen = false
        restoreGrid = true
        pageFade += 1
    }

    fun mediaKey(item: OpenMedia): String {
        val trashed = item.trash
        return if (trashed != null) "trash:${trashed.trashPath}" else "media:${item.entry?.path ?: item.playPath}"
    }

    fun showNeighbor(current: OpenMedia) {
        val items = tiles.mapNotNull { tile ->
            when (tile) {
                is Tile.MediaTile -> openEntry(tile.entry)
                is Tile.TrashTile -> openTrash(tile.item)
                else -> null
            }
        }
        val index = items.indexOfFirst { it.playPath == current.playPath }
        val next = items.getOrNull(index + 1) ?: items.getOrNull(index - 1)
        if (next != null && next.playPath != current.playPath) {
            focusedTile = mediaKey(next)
            viewer = next
            infoOpen = false
        } else {
            closeViewer()
        }
    }

    fun stepViewer(delta: Int) {
        val current = viewer ?: return
        val items = tiles.mapNotNull { tile ->
            when (tile) {
                is Tile.MediaTile -> openEntry(tile.entry)
                is Tile.TrashTile -> openTrash(tile.item)
                else -> null
            }
        }
        val index = items.indexOfFirst { it.playPath == current.playPath }
        if (index < 0) return
        val next = items.getOrNull(index + delta) ?: return
        focusedTile = mediaKey(next)
        viewer = next
    }

    BackHandler {
        when {
            dialog != null -> dialog = null
            infoOpen -> infoOpen = false
            viewer != null -> closeViewer()
            gate -> dismissedGate = true
            settingsOpen -> {
                settingsOpen = false
                stack.clear()
                screen = Screen.Photos
            }
            menuOpen -> menuOpen = false
            stack.isNotEmpty() || screen != Screen.Photos -> pop()
            else -> activity?.finishAndRemoveTask()
        }
    }

    val pageAlpha = navFadeAlpha(pageFade)
    val accent = themeAccent(library.settings.themeColor, library.settings.themeShade, library.settings.themeHue)
    val page = pageColor(library.settings.pageLevel, library.settings.pageHue)
    val splash = library.settings.splashPath.ifEmpty { openingSplash }
    var splashDone by remember { mutableStateOf(false) }
    val showSplash = playSplash && splash.isNotEmpty() && !splashDone
    LaunchedEffect(playSplash, splash) {
        if (!playSplash || splash.isEmpty() || splashDone) return@LaunchedEffect
        delay(5000)
        splashDone = true
    }
    if (showSplash) {
        val splashFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { splashFocus.requestFocus() } }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(splashFocus)
                .clickable { splashDone = true }
                .onPreviewKeyEvent { event ->
                    val keyCode = event.nativeKeyEvent.keyCode
                    if (keyCode == KeyEvent.KEYCODE_BACK) {
                        activity?.finishAndRemoveTask()
                        return@onPreviewKeyEvent true
                    }
                    splashDone = true
                    true
                },
        ) {
            SplashMedia(splash, Modifier.fillMaxSize())
        }
        return
    }
    val menuFraction by animateFloatAsState(
        targetValue = if (menuOpen) 0.15f else 0f,
        animationSpec = tween(280),
        label = "menu",
    )
    CompositionLocalProvider(LocalAccent provides accent) {
    MiGalTheme(accent) {
    Box(Modifier.fillMaxSize().background(page)) {
        if (screen == Screen.Photos && library.settings.homeBackground.isNotEmpty()) {
            SplashMedia(
                path = library.settings.homeBackground,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(Modifier.fillMaxSize()) {
            if (menuOpen || menuFraction > 0.01f) {
                Column(
                    Modifier
                        .weight(if (menuOpen) 0.15f else menuFraction.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(vertical = 28.dp)
                        .onPreviewKeyEvent { event ->
                            val native = event.nativeKeyEvent
                            if (native.action == KeyEvent.ACTION_DOWN &&
                                native.repeatCount == 0 &&
                                native.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                            ) {
                                menuOpen = false
                                true
                            } else {
                                false
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MenuLabel("HOME", screen == Screen.Photos && stack.isEmpty(), menuFocus) {
                        menuOpen = false
                        settingsOpen = false
                        stack.clear()
                        screen = Screen.Photos
                    }
                    MenuLabel("SETTINGS", settingsOpen) {
                        menuOpen = false
                        settingsOpen = true
                    }
                    MenuLabel("FAVORITES", screen == Screen.Favorites) {
                        menuOpen = false
                        section(Screen.Favorites, screen == Screen.Favorites)
                    }
                    MenuLabel("TRASH", screen == Screen.Trash) {
                        menuOpen = false
                        section(Screen.Trash, screen == Screen.Trash)
                    }
                }
            }

            Box(
                Modifier
                    .weight(if (menuOpen || menuFraction > 0.01f) (1f - menuFraction).coerceAtLeast(0.5f) else 1f)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = pageAlpha },
            ) {
                Column(Modifier.fillMaxSize()) {
                if (screen != Screen.Photos) {
                Header(
                    library = visible,
                    screen = screen,
                    canGoBack = stack.isNotEmpty(),
                    onBack = { pop() },
                    onNewFolder = {
                        val parent = sdParent(library, screen) ?: return@Header
                        dialog = GalleryDialog.MakeFolder(parent, null)
                    },
                )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !library.accessGranted -> LockState(onAllow)
                        library.scanning && tiles.isEmpty() -> CenterNote("Looking through storage…")
                        tiles.isEmpty() -> CenterNote(emptyCopy(screen))
                        screen == Screen.Photos -> Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (index in tiles.indices) {
                                val tile = tiles[index]
                                TileCell(
                                    tile = tile,
                                    onClick = {
                                        if (settingsOpen) return@TileCell
                                        if (tile is Tile.VolumeTile) {
                                            push(Screen.Storage(removable = tile.volume.kind != VolumeKind.INTERNAL))
                                        }
                                    },
                                    onLongClick = { onPickCover(tile.key) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(150.dp)
                                        .onPreviewKeyEvent { event ->
                                            val native = event.nativeKeyEvent
                                            if (index == 0 &&
                                                native.action == KeyEvent.ACTION_DOWN &&
                                                native.repeatCount == 0 &&
                                                native.keyCode == KeyEvent.KEYCODE_DPAD_LEFT &&
                                                !menuOpen
                                            ) {
                                                menuOpen = true
                                                true
                                            } else if (
                                                menuOpen &&
                                                native.action == KeyEvent.ACTION_DOWN &&
                                                native.repeatCount == 0 &&
                                                native.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                            ) {
                                                menuOpen = false
                                                true
                                            } else {
                                                false
                                            }
                                        },
                                    requester = if (index == 0) firstFocus else null,
                                    contentAlpha = 0.7f,
                                )
                            }
                        }
                        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                            val gap = if (screen is Screen.Folder) 8.dp else 12.dp
                            val pad = 16.dp
                            val rowHeight = (((maxHeight - pad * 2 - 12.dp * 3) / 4) * 1.1f).coerceAtLeast(72.dp)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                state = gridState,
                                contentPadding = PaddingValues(pad),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalArrangement = Arrangement.spacedBy(gap),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                itemsIndexed(
                                    tiles,
                                    key = { _, tile -> tile.key },
                                    contentType = { _, tile -> tile::class },
                                ) { index, tile ->
                                    TileCell(
                                        tile = tile,
                                        onClick = {
                                            openTile(tile, ::push) { opened ->
                                                focusedTile = tile.key
                                                viewer = opened
                                                infoOpen = false
                                                settingsOpen = false
                                                viewerFade += 1
                                            }
                                        },
                                        onLongClick = when (tile) {
                                            is Tile.MediaTile -> {
                                                { dialog = GalleryDialog.FileMenu(tile.entry) }
                                            }
                                            is Tile.FolderTile -> {
                                                { dialog = GalleryDialog.FolderDelete(tile.path, tile.name) }
                                            }
                                            else -> null
                                        },
                                        modifier = Modifier.height(rowHeight).fillMaxWidth(),
                                        zoom = (
                                            screen is Screen.Folder ||
                                                screen is Screen.VolumeRoot ||
                                                screen is Screen.Storage ||
                                                screen == Screen.Favorites
                                            ) && tile is Tile.MediaTile,
                                        requester = when {
                                            tile.key == focusedTile -> returnFocus
                                            index == 0 -> firstFocus
                                            else -> null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        if (settingsOpen) {
            SettingsPanel(
                library = library,
                focusRequester = settingsFocus,
                onAllow = onAllow,
                onSettings = { vm.updateSettings(it) },
                onPickFolder = onPickFolder,
                onPickSplash = onPickSplash,
                onPickBackground = onPickBackground,
                onEmptyTrash = {
                    if (library.trash.isNotEmpty()) dialog = GalleryDialog.Purge(library.trash)
                },
            )
        }

        if (gate) {
            Gate(onAllow = onAllow, onLater = { dismissedGate = true })
        }

        if (ui.message != null) {
            Text(
                ui.message ?: "",
                color = Paper,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .background(Raised, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

    }

    val open = viewer
    if (open != null) {
        Dialog(
            onDismissRequest = { closeViewer() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val viewerAlpha = navFadeAlpha(viewerFade)
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = viewerAlpha }) {
            ViewerPane(
                item = open,
                library = library,
                loopVideos = library.settings.loopVideos,
                infoOpen = infoOpen,
                onClose = { closeViewer() },
                onToggleInfo = { infoOpen = !infoOpen },
                onDelete = {
                    val trashed = open.trash
                    if (trashed != null) {
                        dialog = GalleryDialog.Purge(listOf(trashed))
                    } else if (open.entry != null) {
                        val currentItem = open
                        vm.trash(open.entry)
                        showNeighbor(currentItem)
                    }
                },
                onRestore = {
                    val trashed = open.trash ?: return@ViewerPane
                    vm.restore(trashed)
                    viewer = null
                    infoOpen = false
                },
                onFavorite = {
                    val path = open.libraryPath ?: return@ViewerPane
                    vm.toggleFavorite(path)
                },
                onShare = { dialog = GalleryDialog.Share(open.playPath, open.mime, open.title) },
                onCopy = {
                    val entry = open.entry ?: return@ViewerPane
                    dialog = GalleryDialog.Pick(entry, move = false)
                },
                onMove = {
                    val entry = open.entry ?: return@ViewerPane
                    dialog = GalleryDialog.Pick(entry, move = true)
                },
                onPrevious = { stepViewer(-1) },
                onNext = { stepViewer(1) },
            )
            }
        }
    }

    when (val current = dialog) {
        null -> Unit
        is GalleryDialog.Purge -> PurgeDialog(
            items = current.items,
            onCancel = { dialog = null },
            onConfirm = {
                val viewing = viewer
                val removed = viewing?.trash != null &&
                    current.items.any { it.trashPath == viewing.trash?.trashPath }
                vm.purge(current.items)
                if (removed && viewing != null) showNeighbor(viewing)
                dialog = null
            },
        )
        is GalleryDialog.Share -> {
            val ready = vm.shareUri(current.path, current.mime)
            val targets = if (ready == null) emptyList() else shareTargets(context, ready.first, ready.second)
            ShareDialog(
                title = current.title,
                targets = targets,
                onPick = { target ->
                    val again = vm.shareUri(current.path, current.mime) ?: return@ShareDialog
                    runCatching { sendShare(context, again.first, again.second, target) }
                    dialog = null
                },
                onClose = { dialog = null },
            )
        }
        is GalleryDialog.Pick -> PickDialog(
            move = current.move,
            folders = sdFolders(library),
            onPick = { dest ->
                if (current.move) vm.moveTo(current.entry, dest) else vm.copyTo(current.entry, dest)
                dialog = null
            },
            onNewFolder = {
                val parent = moveParent(library, screen)
                if (parent != null) dialog = GalleryDialog.MakeFolder(parent, current)
            },
            onClose = { dialog = null },
        )
        is GalleryDialog.MakeFolder -> FolderDialog(
            onCreate = { name ->
                if (name.isNotEmpty() && vm.createFolder(current.parent, name)) dialog = current.resume
            },
            onClose = { dialog = current.resume },
        )
        is GalleryDialog.FileMenu -> FileActionsDialog(
            title = current.entry.title,
            onDelete = {
                vm.trash(current.entry)
                dialog = null
            },
            onMove = { dialog = GalleryDialog.Pick(current.entry, move = true) },
            onCopy = { dialog = GalleryDialog.Pick(current.entry, move = false) },
            onShare = { dialog = GalleryDialog.Share(current.entry.path, current.entry.mime, current.entry.title) },
            onClose = { dialog = null },
        )
        is GalleryDialog.FolderDelete -> DeleteFolderDialog(
            name = current.name,
            onDelete = { dialog = GalleryDialog.FolderConfirm(current.path, current.name) },
            onScreensaver = {
                vm.setScreensaver(current.path)
                dialog = null
            },
            onClose = { dialog = null },
        )
        is GalleryDialog.FolderConfirm -> ConfirmFolderDialog(
            name = current.name,
            onYes = {
                vm.deleteFolder(current.path)
                dialog = null
            },
            onNo = { dialog = null },
        )
    }
    }
    }
}

@Composable
private fun navFadeAlpha(token: Int): Float {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(token) {
        if (token == 0) return@LaunchedEffect
        alpha.snapTo(0f)
        alpha.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    return alpha.value
}

@Composable
private fun SplashMedia(path: String, modifier: Modifier) {
    val lower = path.lowercase()
    val video = lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".mov")
    if (video) {
        AndroidView(
            factory = { viewContext ->
                VideoView(viewContext).apply {
                    setVideoPath(path)
                    setOnPreparedListener { player ->
                        player.isLooping = true
                        start()
                    }
                }
            },
            modifier = modifier,
        )
        return
    }
    if (lower.endsWith(".gif")) {
        val context = LocalContext.current
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(File(path))
                .decoderFactory(
                    if (Build.VERSION.SDK_INT >= 28) ImageDecoderDecoder.Factory() else GifDecoder.Factory(),
                )
                .build(),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = modifier,
        )
        return
    }
    Thumb(path = path, video = false, modifier = modifier)
}

private fun openTile(tile: Tile, push: (Screen) -> Unit, view: (OpenMedia) -> Unit) {
    when (tile) {
        is Tile.VolumeTile -> push(Screen.VolumeRoot(tile.volume.root))
        is Tile.FolderTile -> push(Screen.Folder(tile.path))
        is Tile.PersonTile -> push(Screen.Person(tile.person.id))
        is Tile.MediaTile -> view(openEntry(tile.entry))
        is Tile.TrashTile -> view(openTrash(tile.item))
    }
}

@Composable
private fun MenuLabel(
    text: String,
    selected: Boolean,
    requester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (focused) LocalAccent.current else Paper,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(textAlign = TextAlign.Center),
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun Header(
    library: Library,
    screen: Screen,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onNewFolder: () -> Unit,
) {
    val (title, subtitle) = screenTitle(library, screen)
    val sub = if (library.scanning && library.accessGranted) "$subtitle · updating" else subtitle
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            Box(
                Modifier
                    .size(28.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = Paper,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text("Mi-Gal", color = LocalAccent.current, fontFamily = FontFamily.Serif, fontSize = 10.sp, lineHeight = 11.sp)
            Text(
                title,
                color = Paper,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(sub, color = Muted, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (sdParent(library, screen) != null) {
            Text(
                "New folder",
                color = Paper,
                fontSize = 12.sp,
                modifier = Modifier
                    .border(1.dp, Line, RoundedCornerShape(8.dp))
                    .clickable(onClick = onNewFolder)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun LockState(onAllow: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = LocalAccent.current, modifier = Modifier.padding(bottom = 12.dp))
        Text("All files access is off", color = Paper, fontFamily = FontFamily.Serif, fontSize = 28.sp)
        Text(
            "Mi-Gal needs it to see, copy, and delete photos, GIFs, and videos on internal storage, SD cards, and USB.",
            color = Muted,
            modifier = Modifier.padding(top = 8.dp, bottom = 18.dp).width(420.dp),
        )
        TvButton("Open settings", onAllow)
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 16.sp)
    }
}

@Composable
private fun Gate(onAllow: () -> Unit, onLater: () -> Unit) {
    val allow = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { allow.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Mi-Gal", color = LocalAccent.current, fontFamily = FontFamily.Serif, fontSize = 18.sp)
            Text("See every photo, GIF, and video", color = Paper, fontFamily = FontFamily.Serif, fontSize = 34.sp)
            Text(
                "Allow all files access so folders on internal storage, SD cards, and USB show up here. Nothing is uploaded. Mi-Gal stays on this device.",
                color = Muted,
                fontSize = 16.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                TvButton("Allow", onAllow, requester = allow)
                TvButton("Not now", onLater, filled = false)
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SettingsPanel(
    library: Library,
    focusRequester: FocusRequester,
    onAllow: () -> Unit,
    onSettings: (Settings) -> Unit,
    onPickFolder: () -> Unit,
    onPickSplash: () -> Unit,
    onPickBackground: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    var themePage by remember { mutableStateOf(false) }
    var explorerPage by remember { mutableStateOf(false) }
    var screensaverPage by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<FocusRequester?>(null) }
    val scroll = rememberScrollState()
    val themeScroll = rememberScrollState()
    val explorerScroll = rememberScrollState()
    val screensaverScroll = rememberScrollState()
    val explorerEntry = remember { FocusRequester() }
    val themingEntry = remember { FocusRequester() }
    val screensaverEntry = remember { FocusRequester() }
    val themeFirst = remember { FocusRequester() }
    val screensaverFirst = remember { FocusRequester() }
    val onRoot = !themePage && !explorerPage && !screensaverPage
    BackHandler(enabled = themePage || explorerPage || screensaverPage) {
        pendingRestore = when {
            explorerPage -> explorerEntry
            screensaverPage -> screensaverEntry
            else -> themingEntry
        }
        explorerPage = false
        themePage = false
        screensaverPage = false
    }
    LaunchedEffect(onRoot) {
        if (!onRoot) return@LaunchedEffect
        val target = pendingRestore ?: focusRequester
        pendingRestore = null
        focusItem(target)
    }
    val pageScroll = when {
        themePage -> themeScroll
        explorerPage -> explorerScroll
        screensaverPage -> screensaverScroll
        else -> scroll
    }
    key(when {
        themePage -> "theme"
        explorerPage -> "explorer"
        screensaverPage -> "screensaver"
        else -> "root"
    }) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusProperties {
                exit = { direction ->
                    if (direction == FocusDirection.Left) FocusRequester.Cancel else FocusRequester.Default
                }
            }
            .verticalScroll(pageScroll)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (themePage) {
            ThemePage(
                library = library,
                onSettings = onSettings,
                onBack = {
                    pendingRestore = themingEntry
                    themePage = false
                },
                onSplash = onPickSplash,
                onBackground = onPickBackground,
                initialFocus = themeFirst,
            )
            return@Column
        }
        if (explorerPage) {
            ExplorerPage(
                library = library,
                onSettings = onSettings,
            )
            return@Column
        }
        if (screensaverPage) {
            ScreensaverSpeedPage(
                settings = library.settings,
                onSettings = onSettings,
                initialFocus = screensaverFirst,
            )
            return@Column
        }
        Text("Settings", color = Paper, fontSize = 16.sp)
        SettingCard(requester = focusRequester) {
            UsageBar("Internal", library.volumes.filter { it.kind == VolumeKind.INTERNAL })
        }
        SettingCard {
            UsageBar("SD card / USB", library.volumes.filter { it.kind != VolumeKind.INTERNAL })
        }
        SettingCard {
            ToggleRow(
                title = "Loop videos",
                body = "GIFs always loop.",
                checked = library.settings.loopVideos,
                onChecked = { onSettings(library.settings.copy(loopVideos = it)) },
            )
        }
        SettingCard {
            val chosen = library.settings.explorerLabel.ifBlank { "MiXplorer" }
            ThemeEntry(
                "Preferred File Explorer",
                chosen,
                onOpen = { explorerPage = true },
                requester = explorerEntry,
            )
        }
        SettingCard {
            ThemeEntry("Exclude folders", "Choose a folder to hide", onOpen = onPickFolder)
        }
        for (path in library.settings.excludedFolders) {
            val interaction = remember(path) { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val name = path.substringAfterLast('/').ifEmpty { path }
            SettingCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = interaction, indication = null) {
                            onSettings(library.settings.copy(excludedFolders = library.settings.excludedFolders.filter { it != path }))
                        },
                ) {
                    Text(
                        name,
                        color = if (focused) Color.White else Paper,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Hidden · select to show again", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        SettingCard {
            ThemeEntry(
                "Theming",
                "Focus, sidebar, and video bar",
                onOpen = { themePage = true },
                requester = themingEntry,
            )
        }
        SettingCard {
            val context = LocalContext.current
            ThemeEntry("Start Screensaver", "Play the folder you set", onOpen = {
                if (!startScreensaver(context)) {
                    android.widget.Toast.makeText(
                        context,
                        "Pick Mi-Gal under Settings, Display, Screensaver.",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            })
        }
        SettingCard {
            ThemeEntry(
                "Screensaver settings",
                "Video playback speed",
                onOpen = { screensaverPage = true },
                requester = screensaverEntry,
            )
        }
        SettingCard {
            Text(
                "Deleted items stay in a hidden .MiGalTrash folder on the same storage until you delete them forever.",
                color = Muted,
                fontSize = 12.sp,
            )
            TvButton("Empty trash", onEmptyTrash, danger = true, modifier = Modifier.padding(top = 10.dp))
        }
        UpgradeCard()
    }
    }
}

@Composable
private fun ScreensaverSpeedPage(
    settings: Settings,
    onSettings: (Settings) -> Unit,
    initialFocus: FocusRequester,
) {
    val speeds = listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f)
    val focusedSpeed = speeds.firstOrNull { kotlin.math.abs(it - settings.screensaverSpeed) < 0.001f } ?: speeds.first()
    var cityLookup by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { focusItem(initialFocus) }
    Text("Screensaver settings", color = Paper, fontSize = 16.sp)
    SettingCard {
        Text("Video speed", color = Paper, fontSize = 15.sp)
        Row(
            Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (value in speeds) {
                val label = String.format(java.util.Locale.US, "%.1f", value)
                val interaction = remember(label) { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val accent = LocalAccent.current
                Box(
                    Modifier
                        .size(57.6.dp)
                        .then(if (value == focusedSpeed) Modifier.focusRequester(initialFocus) else Modifier)
                        .border(
                            width = if (focused || value == focusedSpeed) 2.dp else 1.dp,
                            color = if (focused) accent else Color.White,
                            shape = CircleShape,
                        )
                        .background(if (focused) accent else Color.Black, CircleShape)
                        .clickable(interactionSource = interaction, indication = null) {
                            onSettings(settings.copy(screensaverSpeed = value))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
    SettingCard {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Favorites", color = if (focused) Color.White else Paper, fontSize = 15.sp)
                Text(
                    if (settings.screensaverFavorites) "Play favorites" else "Play the set folder",
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
            PillSwitch(
                checked = settings.screensaverFavorites,
                onChecked = { onSettings(settings.copy(screensaverFavorites = it)) },
                interaction = interaction,
            )
        }
    }
    SettingCard {
        Text("Clock", color = Paper, fontSize = 15.sp)
        Text("AM/PM", color = Muted, fontSize = 12.sp)
        CornerChoices(
            selected = settings.clockCorner,
            onPick = { onSettings(settings.copy(clockCorner = it)) },
        )
    }
    SettingCard {
        Text("Weather", color = Paper, fontSize = 15.sp)
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ChoiceChip("Current", settings.weatherMode != "forecast") {
                onSettings(settings.copy(weatherMode = "current"))
            }
            ChoiceChip("3-day", settings.weatherMode == "forecast") {
                onSettings(settings.copy(weatherMode = "forecast"))
            }
        }
        CornerChoices(
            selected = settings.weatherCorner,
            onPick = { onSettings(settings.copy(weatherCorner = it)) },
        )
    }
    SettingCard {
        Text("City", color = Paper, fontSize = 15.sp)
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                settings.weatherCity.ifBlank { "Not set" },
                color = Paper,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 12.dp),
            )
            LookupField(
                value = cityLookup,
                placeholder = "City",
                onValue = { typed ->
                    val next = typed.take(40)
                    cityLookup = next
                    val city = next.trim()
                    if (city.isNotEmpty() && city != settings.weatherCity) {
                        Log.i("MiGalWeather", "saved city='$city'")
                        onSettings(settings.copy(weatherCity = city))
                    }
                },
                onCommit = { typed ->
                    val city = typed.trim()
                    if (city.isNotEmpty()) {
                        onSettings(settings.copy(weatherCity = city))
                        cityLookup = ""
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private val ScreensaverCorners = listOf(
    "upper-left" to "Upper Left",
    "lower-left" to "Lower Left",
    "upper-right" to "Upper Right",
    "lower-right" to "Lower Right",
)

@Composable
private fun CornerChoices(
    selected: String,
    onPick: (String) -> Unit,
) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ScreensaverCorners.forEach { (id, label) ->
            val interaction = remember(id) { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    color = if (focused) Color.White else Paper,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                PillSwitch(
                    checked = selected == id,
                    onChecked = { on -> if (on) onPick(id) },
                    interaction = interaction,
                )
            }
        }
    }
}

@Composable
private fun PillSwitch(
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    interaction: MutableInteractionSource,
) {
    Switch(
        checked = checked,
        onCheckedChange = onChecked,
        interactionSource = interaction,
        colors = SwitchDefaults.colors(
            checkedTrackColor = LocalAccent.current,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFF6E6E6E),
            uncheckedThumbColor = Color(0xFFD0D0D0),
            checkedBorderColor = LocalAccent.current,
            uncheckedBorderColor = Color(0xFF6E6E6E),
        ),
    )
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    requester: FocusRequester? = null,
    onPick: () -> Unit,
) {
    val interaction = remember(label) { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (selected || focused) Color.White else Line,
                shape = RoundedCornerShape(8.dp),
            )
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onPick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected || focused) Color.White else Paper, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun LookupField(
    value: String,
    placeholder: String,
    onValue: (String) -> Unit,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latest = remember { mutableStateOf(value) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            latest.value = it
            onValue(it)
        },
        singleLine = true,
        placeholder = { Text(placeholder, color = Muted, fontSize = 14.sp) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onCommit(latest.value) }),
        modifier = modifier.onFocusChanged { if (!it.isFocused) onCommit(latest.value) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Paper,
            unfocusedTextColor = Paper,
            focusedBorderColor = Color.White,
            unfocusedBorderColor = Line,
            cursorColor = Color.White,
        ),
    )
}

@Composable
private fun UpgradeCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    var checking by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var release by remember { mutableStateOf<AppRelease?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var resumeDownload by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    fun beginDownload(item: AppRelease) {
        job?.cancel()
        progress = 0
        job = scope.launch {
            val downloaded = runCatching {
                downloadRelease(context, item.apkUrl) { progress = it }
            }
            val file = downloaded.getOrNull()
            if (file == null) {
                progress = null
                note = "Download failed"
                return@launch
            }
            progress = null
            release = null
            delay(150)
            runCatching { installDownloadedApk(context, file) }
                .onFailure { note = "Couldn't open the installer" }
        }
    }

    DisposableEffect(owner, resumeDownload, release) {
        val observer = LifecycleEventObserver { _, event ->
            val pending = release
            if (event == Lifecycle.Event.ON_RESUME && resumeDownload && pending != null && canInstallPackages(context)) {
                resumeDownload = false
                beginDownload(pending)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    SettingCard {
        Column(
            Modifier
                .fillMaxWidth()
                .background(accent, RoundedCornerShape(10.dp))
                .border(
                    width = if (focused) 2.dp else 0.dp,
                    color = Color.White,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(interactionSource = interaction, indication = null) {
                    if (checking) return@clickable
                    checking = true
                    note = ""
                    scope.launch {
                        val result = runCatching { fetchLatestRelease() }
                        checking = false
                        val found = result.getOrNull()
                        if (found == null) {
                            note = "Couldn't check for an upgrade"
                            return@launch
                        }
                        if (releaseIsNewer(found.tag, installedVersion(context))) {
                            release = found
                            progress = null
                        } else {
                            note = "You're on the latest version"
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (checking) "Checking…" else "Check for Upgrade",
                color = Color.White,
                fontSize = 15.sp,
            )
            if (note.isNotEmpty()) {
                Text(note, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
    }

    val shown = release
    if (shown != null) {
        Dialog(
            onDismissRequest = {
                if (progress == null) {
                    job?.cancel()
                    release = null
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier
                        .width(520.dp)
                        .background(Color.Black, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(shown.title, color = Paper, fontSize = 16.sp)
                    Text(shown.tag, color = Muted, fontSize = 12.sp)
                    if (shown.notes.isNotEmpty()) {
                        Text(shown.notes, color = Paper, fontSize = 13.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                    if (progress != null) {
                        Text("Downloading", color = Paper, fontSize = 14.sp)
                        Text("${progress ?: 0}%", color = accent, fontSize = 16.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val updateRequester = remember { FocusRequester() }
                        LaunchedEffect(shown.tag) { runCatching { updateRequester.requestFocus() } }
                        val updateFocus = remember { MutableInteractionSource() }
                        val updateFocused by updateFocus.collectIsFocusedAsState()
                        val laterFocus = remember { MutableInteractionSource() }
                        val laterFocused by laterFocus.collectIsFocusedAsState()
                        Box(
                            Modifier
                                .weight(1f)
                                .focusRequester(updateRequester)
                                .background(accent, RoundedCornerShape(10.dp))
                                .border(if (updateFocused) 2.dp else 0.dp, Color.White, RoundedCornerShape(10.dp))
                                .clickable(interactionSource = updateFocus, indication = null) {
                                    if (progress != null) return@clickable
                                    if (!canInstallPackages(context)) {
                                        resumeDownload = true
                                        openUnknownSources(context)
                                    } else {
                                        beginDownload(shown)
                                    }
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Update", color = Color.White, fontSize = 15.sp)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .border(if (laterFocused) 2.dp else 1.dp, Color.White, RoundedCornerShape(10.dp))
                                .clickable(interactionSource = laterFocus, indication = null) {
                                    job?.cancel()
                                    progress = null
                                    resumeDownload = false
                                    release = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Later", color = Color.White, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

private val BasicColors = listOf(
    "black", "white", "red", "orange", "yellow", "green", "cyan", "blue", "purple", "pink",
)

@Composable
private fun ColorChoices(
    choices: List<String>,
    selected: String,
    selectedFocus: FocusRequester?,
    colorOf: (String) -> Color,
    onPick: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    Row(
        Modifier
            .padding(top = 8.dp)
            .horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (name in choices) {
            val isSelected = selected == name
            val interaction = remember(name) { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val intoView = remember(name) { BringIntoViewRequester() }
            LaunchedEffect(focused) {
                if (focused) intoView.bringIntoView()
            }
            Box(
                Modifier
                    .size(68.dp)
                    .bringIntoViewRequester(intoView)
                    .then(if (isSelected && selectedFocus != null) Modifier.focusRequester(selectedFocus) else Modifier)
                    .clickable(interactionSource = interaction, indication = null) { onPick(name) }
                    .border(
                        width = if (focused) 2.dp else 0.dp,
                        color = Color.White,
                        shape = CircleShape,
                    )
                    .padding(if (focused) 4.dp else 0.dp)
                    .background(colorOf(name), CircleShape),
            )
        }
    }
}

@Composable
private fun StepRow(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.width(72.dp))
        StepButton("-") { onChange((value - 1).coerceAtLeast(min)) }
        StepButton("+") { onChange((value + 1).coerceAtMost(max)) }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .size(width = 44.dp, height = 30.dp)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = Color.White,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Paper, fontSize = 18.sp)
    }
}

@Composable
private fun SettingCard(
    requester: FocusRequester? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (requester != null) {
                    Modifier
                        .focusRequester(requester)
                        .focusable(interactionSource = interaction)
                        .border(
                            width = if (focused) 1.dp else 0.dp,
                            color = LocalAccent.current,
                            shape = RoundedCornerShape(12.dp),
                        )
                } else {
                    Modifier
                },
            )
            .background(Color(0xFF050505), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        content = content,
    )
}

@Composable
private fun PlainCard(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .fillMaxWidth()
            .background(Color(0xFF050505), RoundedCornerShape(12.dp))
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = Color.White,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, color = if (focused) Color.White else Paper, fontSize = 16.sp)
    }
}

@Composable
private fun UsageBar(label: String, volumes: List<com.migal.tv.VolumeInfo>, modifier: Modifier = Modifier) {
    val total = volumes.sumOf { it.totalBytes }
    val free = volumes.sumOf { it.freeBytes }
    val used = (total - free).coerceAtLeast(0L)
    val fraction = if (total <= 0L) 0f else used.toFloat() / total.toFloat()
    Column(modifier.fillMaxWidth()) {
        Text(label, color = Paper, fontSize = 15.sp)
        Text(
            "${formatBytes(used)} used · ${formatBytes(free)} free",
            color = Muted,
            fontSize = 12.sp,
        )
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(4.dp)
                .background(Line, RoundedCornerShape(99.dp)),
        ) {
            if (fraction > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .height(4.dp)
                        .background(LocalAccent.current, RoundedCornerShape(99.dp)),
                )
            }
        }
    }
}

private suspend fun focusItem(requester: FocusRequester) {
    repeat(5) { attempt ->
        delay(if (attempt == 0) 40 else 50)
        try {
            requester.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }
}

@Composable
private fun ExplorerPage(
    library: Library,
    onSettings: (Settings) -> Unit,
) {
    val context = LocalContext.current
    val explorers = remember { installedFileExplorers(context) }
    val settings = library.settings
    val selected = settings.explorerPackage
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusItem(first) }
    Text("Preferred File Explorer", color = Paper, fontSize = 16.sp)
    SettingCard {
        ThemeEntry(
            title = "System picker",
            body = if (selected == "system") "Selected" else "Android's own picker",
            onOpen = {
                onSettings(settings.copy(explorerPackage = "system", explorerLabel = "System picker"))
            },
            requester = first,
        )
    }
    if (explorers.isEmpty()) {
        SettingCard {
            Text("No other file explorers found", color = Muted, fontSize = 12.sp)
        }
    }
    for (app in explorers) {
        SettingCard {
            ThemeEntry(
                title = app.label,
                body = if (selected == app.packageName) "Selected" else "Use this explorer",
                onOpen = {
                    onSettings(settings.copy(explorerPackage = app.packageName, explorerLabel = app.label))
                },
            )
        }
    }
}

@Composable
private fun ThemeEntry(
    title: String,
    body: String,
    onOpen: () -> Unit,
    requester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .border(
                width = if (focused) 1.dp else 0.dp,
                color = LocalAccent.current,
                shape = RoundedCornerShape(10.dp),
            )
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (focused) Color.White else Paper, fontSize = 15.sp)
            Text(body, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ThemePage(
    library: Library,
    onSettings: (Settings) -> Unit,
    onBack: () -> Unit,
    onSplash: () -> Unit,
    onBackground: () -> Unit,
    initialFocus: FocusRequester,
) {
    val settings = library.settings
    LaunchedEffect(Unit) { focusItem(initialFocus) }
    val choices = BasicColors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    SettingCard {
        Text(
            "Back",
            color = if (focused) Color.White else Paper,
            fontSize = 15.sp,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = if (focused) 1.dp else 0.dp,
                    color = LocalAccent.current,
                    shape = RoundedCornerShape(10.dp),
                )
                .focusRequester(initialFocus)
                .clickable(interactionSource = interaction, indication = null, onClick = onBack),
        )
    }
    Text("Theming", color = Paper, fontSize = 16.sp)
    SettingCard {
        Text("Theme color", color = Paper, fontSize = 15.sp)
        Text("Focus, icons, and the video bar", color = Muted, fontSize = 12.sp)
        ColorChoices(
            choices = choices,
            selected = settings.themeColor,
            selectedFocus = null,
            colorOf = { name ->
                if (name == settings.themeColor) themeAccent(name, settings.themeShade, settings.themeHue)
                else baseColor(name)
            },
            onPick = { onSettings(settings.copy(themeColor = it)) },
        )
    }
    SettingCard {
        StepRow("Shade", settings.themeShade, -18, 18) {
            onSettings(settings.copy(themeShade = it))
        }
    }
    SettingCard {
        StepRow("Hue", settings.themeHue, -60, 60) {
            onSettings(settings.copy(themeHue = it))
        }
    }
    if (settings.homeBackground.isEmpty()) {
        SettingCard {
            Text("Background", color = Paper, fontSize = 15.sp)
            Text("Used when no image is set", color = Muted, fontSize = 12.sp)
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(68.dp)
                        .background(pageColor(settings.pageLevel, settings.pageHue), CircleShape),
                )
                StepButton("-") {
                    onSettings(settings.copy(pageLevel = (settings.pageLevel - 1).coerceAtLeast(0)))
                }
                StepButton("+") {
                    onSettings(settings.copy(pageLevel = (settings.pageLevel + 1).coerceAtMost(60)))
                }
            }
        }
        SettingCard {
            StepRow("Hue", settings.pageHue, -60, 60) {
                onSettings(settings.copy(pageHue = it))
            }
        }
    }
    SettingCard {
        ThemeEntry("Change Splash", "Pick an image, GIF, or video", onOpen = onSplash)
    }
    SettingCard {
        ThemeEntry("Remove Splash", "Clear the custom splash", onOpen = {
            onSettings(settings.copy(splashPath = ""))
        })
    }
    SettingCard {
        ThemeEntry(
            "First page background",
            if (settings.homeBackground.isEmpty()) "Pick an image, GIF, or video" else "Background set",
            onOpen = onBackground,
        )
    }
    SettingCard {
        ThemeEntry("Remove background", "First page only", onOpen = {
            onSettings(settings.copy(homeBackground = ""))
        })
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    requester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = if (focused) Color.White else Paper, fontSize = 15.sp)
            Text(body, color = Muted, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            interactionSource = interaction,
            modifier = if (requester != null) Modifier.focusRequester(requester) else Modifier,
            colors = SwitchDefaults.colors(
                checkedTrackColor = LocalAccent.current,
                checkedThumbColor = Ink,
                uncheckedTrackColor = Line,
                uncheckedThumbColor = Paper,
                checkedBorderColor = LocalAccent.current,
                uncheckedBorderColor = Line,
            ),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Muted,
        fontSize = 12.sp,
        letterSpacing = 1.1.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

private fun emptyCopy(screen: Screen): String = when (screen) {
    Screen.Photos -> "No photos or videos on this device yet."
    is Screen.Storage -> if (screen.removable) "Nothing on the SD card or USB drive." else "Nothing on internal storage."
    Screen.Favorites -> "Mark a heart to keep something close."
    Screen.Trash -> "Nothing waiting to be recovered."
    Screen.Volumes -> "No storage volumes found."
    is Screen.Person -> "No photos left in this group."
    else -> "This folder is empty."
}

private fun moveParent(library: Library, screen: Screen): String? {
    when (screen) {
        is Screen.Folder -> if (File(screen.path).isDirectory) return screen.path
        is Screen.VolumeRoot -> if (File(screen.root).isDirectory) return screen.root
        else -> Unit
    }
    val internal = library.volumes.firstOrNull { it.kind == VolumeKind.INTERNAL && File(it.root).isDirectory }
    if (internal != null) return internal.root
    return library.volumes.firstOrNull { File(it.root).isDirectory }?.root
}

private fun openEntry(entry: MediaEntry) = OpenMedia(
    playPath = entry.path,
    title = entry.title,
    kind = entry.kind,
    mime = mimeFor(entry.kind, entry.mime),
    size = entry.size,
    takenAt = entry.takenAt,
    location = entry.path,
    libraryPath = entry.path,
    trash = null,
    entry = entry,
)

private fun openTrash(item: Trashed) = OpenMedia(
    playPath = item.trashPath,
    title = item.title,
    kind = item.kind,
    mime = mimeFor(item.kind, item.mime),
    size = item.size,
    takenAt = item.takenAt,
    location = item.trashPath,
    libraryPath = null,
    trash = item,
    entry = null,
)

private fun mimeFor(kind: MediaKind, mime: String): String {
    if (mime.isNotBlank()) return mime
    return when (kind) {
        MediaKind.GIF -> "image/gif"
        MediaKind.VIDEO -> "video/mp4"
        MediaKind.PHOTO -> "image/jpeg"
    }
}

private fun VolumeKind.short(): String = when (this) {
    VolumeKind.INTERNAL -> "Internal"
    VolumeKind.SD -> "SD"
    VolumeKind.USB -> "USB"
}
