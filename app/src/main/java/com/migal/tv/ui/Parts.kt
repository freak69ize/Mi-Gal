package com.migal.tv.ui

import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.request.videoFrameMillis
import coil.request.videoFrameOption
import coil.request.ImageRequest
import com.migal.tv.MediaKind
import com.migal.tv.Tile
import com.migal.tv.formatBytes
import com.migal.tv.formatClock
import java.io.File
import android.view.KeyEvent

@Composable
fun SideButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    badge: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (focused) Color.White else LocalAccent.current,
            modifier = Modifier.size(16.dp),
        )
        if (badge) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
                    .size(6.dp)
                    .background(LocalAccent.current, CircleShape),
            )
        }
    }
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    filled: Boolean = true,
    requester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val accent = LocalAccent.current
    val background = when {
        danger -> Danger
        filled -> accent
        else -> Raised
    }
    val content = if (filled && !danger) Ink else Paper
    Button(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .border(
                width = if (focused) 1.dp else 0.dp,
                color = if (danger) Paper else accent,
                shape = RoundedCornerShape(12.dp),
            ),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = content),
    ) {
        Text(text)
    }
}

@Composable
fun Thumb(
    path: String?,
    video: Boolean,
    modifier: Modifier = Modifier,
    animate: Boolean = false,
) {
    val context = LocalContext.current
    if (path.isNullOrEmpty()) {
        Box(modifier.background(Raised), contentAlignment = Alignment.Center) {
            Icon(
                if (video) Icons.Outlined.Movie else Icons.Outlined.Image,
                contentDescription = null,
                tint = Muted,
            )
        }
        return
    }
    val model = remember(path, video, animate) {
        ImageRequest.Builder(context)
            .data(File(path))
            .size(360)
            .memoryCacheKey(if (animate) "anim:$path" else if (video) "video:$path" else "still:$path")
            .diskCacheKey(if (animate) "anim:$path" else if (video) "video:$path" else "still:$path")
            .apply {
                when {
                    video -> {
                        decoderFactory(VideoFrameDecoder.Factory())
                        videoFrameMillis(0)
                        videoFrameOption(MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                    animate -> decoderFactory(
                        if (Build.VERSION.SDK_INT >= 28) ImageDecoderDecoder.Factory() else GifDecoder.Factory(),
                    )
                }
            }
            .build()
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(Raised),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TileCell(
    tile: Tile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    requester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    zoom: Boolean = false,
    contentAlpha: Float = 1f,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var swallowClick by remember { mutableStateOf(false) }
    var longPressArmed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused && zoom) 1.14f else 1f,
        animationSpec = tween(460, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "tileZoom",
    )
    Box(
        modifier
            .zIndex(if (focused && zoom) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .border(
                width = if (focused && zoom) 0.dp else if (focused) 1.68.dp else 1.dp,
                color = if (focused && !zoom) LocalAccent.current else Line,
                shape = RoundedCornerShape(16.dp),
            )
            .clip(RoundedCornerShape(16.dp))
            .onPreviewKeyEvent { event ->
                if (onLongClick == null) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val select = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == KeyEvent.KEYCODE_ENTER
                if (!select) return@onPreviewKeyEvent false
                if (native.action == KeyEvent.ACTION_DOWN && native.isLongPress) {
                    longPressArmed = true
                    true
                } else if (native.action == KeyEvent.ACTION_UP && longPressArmed) {
                    longPressArmed = false
                    swallowClick = true
                    onLongClick()
                    true
                } else {
                    false
                }
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    if (swallowClick) swallowClick = false else onClick()
                },
                onLongClick = onLongClick?.let { longClick ->
                    {
                        if (!swallowClick) {
                            swallowClick = true
                            longClick()
                        }
                    }
                },
            ),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = contentAlpha }) {
        when (tile) {
            is Tile.MediaTile -> MediaFace(tile, focused)
            is Tile.TrashTile -> TrashFace(tile)
            is Tile.FolderTile -> FolderFace(
                name = tile.name,
                count = tile.count,
                cover = tile.cover,
                video = looksLikeVideo(tile.cover),
            )
            is Tile.PersonTile -> FolderFace(
                name = tile.person.name,
                count = tile.person.paths.size,
                cover = tile.person.coverPath,
                video = looksLikeVideo(tile.person.coverPath),
                icon = Icons.Outlined.Face,
            )
            is Tile.VolumeTile -> FolderFace(
                name = tile.volume.label,
                count = tile.count,
                cover = tile.cover,
                video = looksLikeVideo(tile.cover),
                icon = Icons.Outlined.Storage,
                detail = "${formatBytes(tile.volume.freeBytes)} free",
            )
        }
        }
    }
}

@Composable
private fun MediaFace(tile: Tile.MediaTile, focused: Boolean) {
    val entry = tile.entry
    Box(Modifier.fillMaxSize()) {
        Thumb(
            path = entry.path,
            video = entry.kind == MediaKind.VIDEO,
            animate = focused && entry.kind == MediaKind.GIF,
            modifier = Modifier.fillMaxSize(),
        )
        if (entry.kind == MediaKind.GIF) {
            Badge("GIF", Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        if (entry.kind == MediaKind.VIDEO) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Paper)
                if (entry.durationMs > 0) {
                    Text(formatClock(entry.durationMs), color = Paper, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TrashFace(tile: Tile.TrashTile) {
    val item = tile.item
    Box(Modifier.fillMaxSize()) {
        Thumb(
            path = item.trashPath,
            video = item.kind == MediaKind.VIDEO,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .background(Color(0xB30B0D11))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(item.title, color = Paper, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FolderFace(
    name: String,
    count: Int,
    cover: String?,
    video: Boolean,
    icon: ImageVector = Icons.Outlined.Folder,
    detail: String? = null,
) {
    Box(Modifier.fillMaxSize()) {
        Thumb(path = cover, video = video, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0x8C0B0D11)))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Icon(icon, contentDescription = null, tint = LocalAccent.current)
            Text(name, color = Paper, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                detail ?: if (count == 1) "1 file" else "$count files",
                color = Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun looksLikeVideo(path: String?): Boolean {
    val lower = path?.lowercase().orEmpty()
    return lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") ||
        lower.endsWith(".mov") || lower.endsWith(".m4v") || lower.endsWith(".avi") ||
        lower.endsWith(".3gp")
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Text(
        text,
        color = Ink,
        fontSize = 11.sp,
        modifier = modifier
            .background(LocalAccent.current, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
