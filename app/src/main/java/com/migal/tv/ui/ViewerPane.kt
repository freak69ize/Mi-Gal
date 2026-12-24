package com.migal.tv.ui

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.migal.tv.Library
import com.migal.tv.MediaEntry
import com.migal.tv.MediaKind
import com.migal.tv.Trashed
import com.migal.tv.formatBytes
import com.migal.tv.formatClock
import com.migal.tv.formatWhen
import kotlinx.coroutines.delay
import java.io.File

data class OpenMedia(
    val playPath: String,
    val title: String,
    val kind: MediaKind,
    val mime: String,
    val size: Long,
    val takenAt: Long,
    val location: String,
    val libraryPath: String?,
    val trash: Trashed?,
    val entry: MediaEntry?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerPane(
    item: OpenMedia,
    library: Library,
    loopVideos: Boolean,
    infoOpen: Boolean,
    onClose: () -> Unit,
    onToggleInfo: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    val context = LocalContext.current
    val surfaceFocus = remember { FocusRequester() }
    val safeFocus = remember(item.playPath) { FocusRequester() }
    var chrome by remember { mutableStateOf(true) }
    var visibleUntil by remember { mutableLongStateOf(SystemClock.uptimeMillis() + 3200L) }
    var focusSafe by remember { mutableStateOf(true) }
    var position by remember(item.playPath) { mutableIntStateOf(0) }
    var duration by remember(item.playPath) { mutableIntStateOf(0) }
    var playing by remember(item.playPath) { mutableStateOf(item.kind == MediaKind.VIDEO) }
    val playerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val infoState = rememberUpdatedState(infoOpen)
    val chromeState = rememberUpdatedState(chrome)
    val safeFocusState = rememberUpdatedState(safeFocus)
    val favorite = item.libraryPath != null && item.libraryPath in library.favorites

    BackHandler(enabled = infoOpen) { onToggleInfo() }

    fun wake(refocus: Boolean) {
        val hidden = !chrome && !infoState.value
        visibleUntil = SystemClock.uptimeMillis() + 3200L
        if (refocus && hidden) focusSafe = true
    }

    LaunchedEffect(item.playPath) {
        if (chromeState.value) focusSafe = true
    }

    LaunchedEffect(Unit) {
        var holdingSurface = false
        while (true) {
            chrome = infoState.value || SystemClock.uptimeMillis() < visibleUntil
            if (focusSafe && chrome && !infoState.value) {
                focusSafe = false
                holdingSurface = false
                delay(60)
                runCatching { safeFocusState.value.requestFocus() }
            }
            val hidden = !chrome && !infoState.value
            if (hidden && !holdingSurface) {
                holdingSurface = true
                runCatching { surfaceFocus.requestFocus() }
            }
            if (!hidden) holdingSurface = false
            val player = playerRef.value
            if (player != null) {
                runCatching {
                    position = player.currentPosition
                    if (player.duration > 0) duration = player.duration
                    playing = player.isPlaying
                }
            }
            delay(150)
        }
    }

    LaunchedEffect(loopVideos) {
        playerRef.value?.isLooping = loopVideos
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(surfaceFocus)
            .focusProperties { canFocus = !chrome }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val barUp = chrome || infoState.value
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (barUp) {
                            visibleUntil = SystemClock.uptimeMillis() + 3200L
                            false
                        } else {
                            if (event.key == Key.DirectionLeft) onPrevious() else onNext()
                            true
                        }
                    }
                    Key.DirectionDown -> {
                        if (!barUp) {
                            visibleUntil = SystemClock.uptimeMillis() + 3200L
                            chrome = true
                            focusSafe = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp -> {
                        if (chrome && !infoState.value) {
                            visibleUntil = 0L
                            chrome = false
                            runCatching { surfaceFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    else -> {
                        if (barUp) visibleUntil = SystemClock.uptimeMillis() + 3200L
                        false
                    }
                }
            }
            .pointerInput(item.playPath) {
                detectTapGestures {
                    val hidden = !chromeState.value && !infoState.value
                    visibleUntil = SystemClock.uptimeMillis() + 3200L
                    if (hidden) focusSafe = true
                }
            },
    ) {
        if (item.kind == MediaKind.VIDEO) {
            AndroidView(
                factory = { viewContext -> TexturePlayer(viewContext) },
                update = { view ->
                    view.onReady = { player ->
                        playerRef.value = player
                        duration = player.duration.coerceAtLeast(0)
                        playing = true
                    }
                    view.onComplete = { if (!loopVideos) playing = false }
                    view.play(item.playPath, loopVideos)
                },
                onRelease = {
                    playerRef.value = null
                    it.releasePlayer()
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (item.kind == MediaKind.GIF) {
            AndroidView(
                factory = { viewContext -> GifDrawView(viewContext) },
                update = { view -> view.load(item.playPath) },
                onRelease = { it.release() },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(item.playPath))
                    .crossfade(120)
                    .build(),
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        ChromeFade(visible = chrome, modifier = Modifier.align(Alignment.TopStart)) {
            IconButton(onClick = onClose, modifier = Modifier.padding(12.dp)) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Paper)
            }
        }

        ChromeFade(visible = chrome, modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0x8C000000))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.kind == MediaKind.VIDEO) {
                    BarIcon(onClick = {
                        wake(false)
                        val player = playerRef.value ?: return@BarIcon
                        runCatching {
                            if (player.isPlaying) player.pause() else player.start()
                            playing = player.isPlaying
                        }
                    }) {
                        Icon(
                            if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Paper,
                        )
                    }
                    val accent = LocalAccent.current
                    Slider(
                        value = position.toFloat().coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
                        onValueChange = { next ->
                            wake(false)
                            position = next.toInt()
                            runCatching { playerRef.value?.seekTo(next.toInt()) }
                        },
                        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                        modifier = Modifier.weight(1f).focusProperties { canFocus = false },
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Line,
                        ),
                        thumb = {},
                        track = { state ->
                            val span = (state.valueRange.endInclusive - state.valueRange.start).takeIf { it > 0f } ?: 1f
                            val fraction = ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)
                            Box(Modifier.fillMaxWidth().height(2.dp), contentAlignment = Alignment.CenterStart) {
                                Box(Modifier.fillMaxWidth().height(2.dp).background(Line, RoundedCornerShape(99.dp)))
                                if (fraction > 0f) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(fraction)
                                            .height(2.dp)
                                            .background(accent, RoundedCornerShape(99.dp)),
                                    )
                                }
                            }
                        },
                    )
                    Text(formatClock(position.toLong()), color = Paper, fontSize = 13.sp)
                } else {
                    Box(Modifier.weight(1f))
                }
                if (item.trash != null) {
                    BarIcon(onClick = onRestore, modifier = Modifier.focusRequester(safeFocus)) {
                        Icon(Icons.Outlined.Undo, contentDescription = "Restore", tint = Paper)
                    }
                }
                BarIcon(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = Paper)
                }
                if (item.libraryPath != null) {
                    BarIcon(
                        onClick = onFavorite,
                        modifier = if (item.trash == null) Modifier.focusRequester(safeFocus) else Modifier,
                    ) {
                        Icon(
                            if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (favorite) LocalAccent.current else Paper,
                        )
                    }
                }
                BarIcon(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Paper)
                }
                BarIcon(onClick = onToggleInfo) {
                    Icon(Icons.Outlined.Info, contentDescription = "Info", tint = if (infoOpen) LocalAccent.current else Paper)
                }
            }
        }

        if (infoOpen) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 28.dp, bottom = 92.dp)
                    .widthIn(max = 460.dp)
                    .background(SurfaceInk, RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        color = Paper,
                        fontFamily = FontFamily.Serif,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = onToggleInfo, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close info", tint = Muted)
                    }
                }
                InfoLine("File", File(item.location).name)
                InfoLine("Path", item.location)
                InfoLine("Date", formatWhen(item.takenAt))
                InfoLine("Size", formatBytes(item.size))
                if (item.entry != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        TvButton("Copy to SD", onCopy, filled = false)
                        TvButton("Move to SD", onMove, filled = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier.border(
            width = if (focused) 2.dp else 0.dp,
            color = LocalAccent.current,
            shape = RoundedCornerShape(12.dp),
        ),
    ) {
        content()
    }
}

@Composable
private fun ChromeFade(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        content()
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, color = Muted, fontSize = 11.sp)
        Text(value, color = Paper, fontSize = 14.sp)
    }
}

private class TexturePlayer(context: android.content.Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var pendingPath: String? = null
    private var openedPath: String? = null
    private var loop = false
    var onReady: (MediaPlayer) -> Unit = {}
    var onComplete: () -> Unit = {}

    init {
        surfaceTextureListener = this
        isOpaque = true
    }

    fun play(path: String, loopVideos: Boolean) {
        loop = loopVideos
        player?.isLooping = loopVideos
        if (path == pendingPath && player != null) return
        pendingPath = path
        openedPath = null
        openIfReady()
    }

    fun releasePlayer() {
        openedPath = null
        pendingPath = null
        runCatching { player?.reset() }
        runCatching { player?.release() }
        player = null
        surface?.release()
        surface = null
    }

    private fun openIfReady() {
        val path = pendingPath ?: return
        val texture = surfaceTexture ?: return
        if (path == openedPath) return
        val current = player ?: MediaPlayer().also { player = it }
        try {
            current.reset()
            if (surface == null) surface = Surface(texture)
            current.setSurface(surface)
            current.setDataSource(path)
            current.isLooping = loop
            current.setOnPreparedListener { prepared ->
                if (pendingPath != path) return@setOnPreparedListener
                prepared.start()
                onReady(prepared)
            }
            current.setOnCompletionListener { onComplete() }
            current.setOnErrorListener { _, _, _ ->
                openedPath = null
                true
            }
            openedPath = path
            current.prepareAsync()
        } catch (_: Exception) {
            openedPath = null
            runCatching { current.reset() }
        }
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        surface?.release()
        surface = Surface(surfaceTexture)
        openedPath = null
        openIfReady()
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
}

private class GifDrawView(context: android.content.Context) : View(context) {
    private var movie: Movie? = null
    private var poster: android.graphics.Bitmap? = null
    private var start = 0L
    private var path = ""
    private var token = 0

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun load(next: String) {
        if (next == path && (movie != null || poster != null)) return
        path = next
        val current = ++token
        poster = null
        movie = null
        start = 0L
        invalidate()
        Thread {
            val still = BitmapFactory.decodeFile(next)
            post {
                if (current != token) return@post
                poster = still
                invalidate()
            }
            val decoded = Movie.decodeFile(next)
            post {
                if (current != token) return@post
                movie = decoded
                start = 0L
                invalidate()
            }
        }.start()
    }

    fun release() {
        token += 1
        movie = null
        poster = null
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val frame = movie
        if (frame != null && frame.width() > 0 && frame.height() > 0) {
            val now = SystemClock.uptimeMillis()
            if (start == 0L) start = now
            val length = frame.duration().coerceAtLeast(1)
            frame.setTime(((now - start) % length).toInt())
            val scale = minOf(width / frame.width().toFloat(), height / frame.height().toFloat())
            canvas.save()
            canvas.translate((width - frame.width() * scale) / 2f, (height - frame.height() * scale) / 2f)
            canvas.scale(scale, scale)
            frame.draw(canvas, 0f, 0f)
            canvas.restore()
            invalidate()
            return
        }
        val still = poster ?: return
        val scale = minOf(width / still.width.toFloat(), height / still.height.toFloat())
        canvas.save()
        canvas.translate((width - still.width * scale) / 2f, (height - still.height * scale) / 2f)
        canvas.scale(scale, scale)
        canvas.drawBitmap(still, 0f, 0f, null)
        canvas.restore()
    }
}
