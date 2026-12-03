package app.kite.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.system.VideoWallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

// The picker's day & night and video parts: the pair grid, the "Use for" choice, the status card and the
// video tab with its looping, muted preview.

/** The night half of a pair tile: the triangle below the top-right → bottom-left diagonal. */
private val NightHalf = GenericShape { size, _ ->
    moveTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
internal fun PairGrid(you: YouColors, onOpen: (ArtPair) -> Unit) {
    WallpaperGrid {
        header(Category.DayNight.blurb)
        items(dayNightPairs, key = { it.id }, contentType = { "pair" }) { p -> PairTile(p, you) { onOpen(p) } }
        bottomSpace()
    }
}

@Composable
private fun PairTile(pair: ArtPair, you: YouColors, onClick: () -> Unit) {
    val context = LocalContext.current
    val dayKey = remember(pair.id, you) { Thumbs.artKey(context, pair.day, you) }
    val nightKey = remember(pair.id, you) { Thumbs.artKey(context, pair.night, you) }
    val day by produceState(Thumbs.peek(dayKey), dayKey) { if (value == null) value = Thumbs.art(context, pair.day, you) }
    val night by produceState(Thumbs.peek(nightKey), nightKey) { if (value == null) value = Thumbs.art(context, pair.night, you) }
    Tile(onClick, pair.name) {
        FadeInImage(day, null)
        Box(Modifier.fillMaxSize().clip(NightHalf)) { FadeInImage(night, null) }
        Row(
            Modifier.align(Alignment.BottomStart).padding(10.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.LightMode, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Outlined.DarkMode, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

/** "Use for: Both · Light mode · Dark mode", over the dark preview. */
@Composable
internal fun UseForRow(selected: WallpaperStore.UseFor, enabled: Boolean, onSelect: (WallpaperStore.UseFor) -> Unit) {
    Column {
        Text("Use for", color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewPill("Both", null, selected == WallpaperStore.UseFor.Both, enabled) { onSelect(WallpaperStore.UseFor.Both) }
            PreviewPill("Light mode", Icons.Outlined.LightMode, selected == WallpaperStore.UseFor.Light, enabled) { onSelect(WallpaperStore.UseFor.Light) }
            PreviewPill("Dark mode", Icons.Outlined.DarkMode, selected == WallpaperStore.UseFor.Dark, enabled) { onSelect(WallpaperStore.UseFor.Dark) }
        }
    }
}

/** Day / Night view switch for the ready-made pairs. */
@Composable
internal fun DayNightSwitch(night: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PreviewPill("Day", Icons.Outlined.LightMode, !night, enabled) { onChange(false) }
        PreviewPill("Night", Icons.Outlined.DarkMode, night, enabled) { onChange(true) }
    }
}

@Composable
private fun PreviewPill(label: String, icon: ImageVector?, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Color.White else Color.Transparent, tween(180), label = "pill")
    val fg = if (on) Color(0xFF111111) else Color.White
    Row(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (on) Color.Transparent else Color.White.copy(alpha = 0.5f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Shown under the categories while day & night is on: both sides at a glance, and a way to turn it off. */
@Composable
internal fun DayNightCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by WallpaperStore.dayNight.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { WallpaperStore.refresh(context) }
    AnimatedVisibility(state.on, enter = fadeIn(tween(200)) + expandVertically(), exit = fadeOut(tween(160)) + shrinkVertically()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SlotThumb(WallpaperStore.Slot.Light, state.hasLight, state.version)
            Spacer(Modifier.width(8.dp))
            SlotThumb(WallpaperStore.Slot.Dark, state.hasDark, state.version)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Day & night is on", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    when {
                        !state.hasLight -> "Open a wallpaper and choose Light mode to finish the pair."
                        !state.hasDark -> "Open a wallpaper and choose Dark mode to finish the pair."
                        else -> "Switches with your phone's dark mode."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { scope.launch { WallpaperStore.dayNightOff(context.applicationContext) } }) { Text("Turn off") }
        }
    }
}

@Composable
private fun SlotThumb(slot: WallpaperStore.Slot, has: Boolean, version: Long) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val wPx = with(density) { 40.dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, slot, has, version) {
        value = if (!has) null else withContext(Dispatchers.IO) {
            runCatching { decodeSampledFile(WallpaperStore.slotFile(context, slot), wPx, wPx * 5 / 3)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(
        Modifier.width(40.dp).height(66.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        FadeInImage(image, null)
        Box(
            Modifier.align(Alignment.BottomCenter).padding(4.dp).size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (slot == WallpaperStore.Slot.Light) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                contentDescription = if (slot == WallpaperStore.Slot.Light) "Light mode" else "Dark mode",
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

// ---- video -------------------------------------------------------------------------------------------

@Composable
internal fun VideoGrid(onPickVideo: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val context = LocalContext.current
    val videos by VideoWallpapers.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { VideoWallpapers.load(context.applicationContext) } }
    // "In use" only while our video wallpaper really is the home wallpaper.
    val active by produceState(false, videos) { value = withContext(Dispatchers.IO) { VideoWallpapers.isActive(context) } }
    // Saved videos, each once, with what they're used for.
    val saved = remember(videos) {
        buildList {
            val light = videos.light
            val dark = videos.dark
            if (light != null && light == dark) add(light to "Both")
            else {
                if (light != null) add(light to "Light mode")
                if (dark != null) add(dark to "Dark mode")
            }
        }
    }
    WallpaperGrid {
        header(Category.Video.blurb)
        item(contentType = "video") {
            Tile(onPickVideo, "Your video") {
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.VideoLibrary, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Your video", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text("From your gallery", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(saved, key = { it.first.name + it.second }, contentType = { "saved-video" }) { (file, use) ->
            SavedVideoTile(file, use, active) { onOpen(VideoItem(Uri.fromFile(file), saved = true)) }
        }
        bottomSpace()
    }
}

@Composable
private fun SavedVideoTile(file: File, use: String, active: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val frame by produceState<ImageBitmap?>(null, file) {
        val (tw, th) = WallpaperSizes.thumb(context)
        value = withContext(Dispatchers.IO) { VideoWallpapers.frame(context, Uri.fromFile(file), tw, th)?.asImageBitmap() }
    }
    Tile(onClick, "Video wallpaper, $use") {
        FadeInImage(frame, null)
        Box(
            Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White) }
        Row(
            Modifier.align(Alignment.BottomStart).padding(10.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.4f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (use) {
                "Light mode" -> Icon(Icons.Outlined.LightMode, null, tint = Color.White, modifier = Modifier.size(14.dp).padding(end = 2.dp))
                "Dark mode" -> Icon(Icons.Outlined.DarkMode, null, tint = Color.White, modifier = Modifier.size(14.dp).padding(end = 2.dp))
            }
            Text(if (active) " In use · $use" else " Saved · $use", color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * A muted, looping, centre-cropped video. Plays only while it's on screen and the launcher is in front;
 * the player is released as soon as it leaves.
 */
@Composable
internal fun VideoPreview(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(uri) { PreviewPlayer(context.applicationContext, uri) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        player.setActive(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> player.setActive(true)
                Lifecycle.Event.ON_PAUSE -> player.setActive(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(factory = { ctx -> TextureView(ctx).also(player::attach) }, modifier = modifier)
}

private class PreviewPlayer(private val context: Context, private val uri: Uri) : TextureView.SurfaceTextureListener {
    private var view: TextureView? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var active = true
    private var videoW = 0
    private var videoH = 0

    fun attach(v: TextureView) {
        view = v
        v.surfaceTextureListener = this
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        v.surfaceTexture?.takeIf { v.isAvailable }?.let(::start)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) = start(st)
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = fit()
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        stop()
        return true
    }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private fun start(st: SurfaceTexture) {
        stop()
        val s = Surface(st)
        surface = s
        val mp = MediaPlayer()
        player = mp
        runCatching {
            if (uri.scheme == "file") mp.setDataSource(uri.path) else mp.setDataSource(context, uri)
            mp.setSurface(s)
            mp.setVolume(0f, 0f)
            mp.isLooping = true
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoW = w
                videoH = h
                fit()
            }
            mp.setOnPreparedListener {
                if (player !== it) return@setOnPreparedListener
                prepared = true
                if (active) it.start()
            }
            mp.setOnErrorListener { _, _, _ -> true }
            mp.prepareAsync()
        }.onFailure { stop() }
    }

    fun setActive(on: Boolean) {
        active = on
        if (prepared) runCatching { if (on) player?.start() else player?.pause() }
    }

    /** Centre-crop: TextureView stretches the frame to the view, so scale it back to the video's shape and beyond. */
    private fun fit() {
        val v = view ?: return
        if (videoW == 0 || videoH == 0 || v.width == 0 || v.height == 0) return
        val s = max(v.width / videoW.toFloat(), v.height / videoH.toFloat())
        val m = Matrix()
        m.setScale(videoW * s / v.width, videoH * s / v.height, v.width / 2f, v.height / 2f)
        v.setTransform(m)
    }

    private fun stop() {
        prepared = false
        player?.let { runCatching { it.release() } }
        player = null
        surface?.release()
        surface = null
    }

    fun release() {
        stop()
        view?.surfaceTextureListener = null
        view = null
    }
}

// ---- decoding ----------------------------------------------------------------------------------------

/** A file decoded at roughly [w]×[h] (power-of-two sampling), never bigger than needed. */
internal fun decodeSampledFile(file: File, w: Int, h: Int): Bitmap? {
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** A gallery photo decoded at about half the screen size for the preview (it's only looked at, not applied). */
internal suspend fun decodeScreenSized(context: Context, uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val (sw, sh) = WallpaperSizes.screen(context)
        val tw = sw / 2
        val th = sh / 2
        val bmp = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val s = max(tw / info.size.width.toFloat(), th / info.size.height.toFloat()).coerceAtMost(1f)
                decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= tw && bounds.outHeight / (sample * 2) >= th) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
        bmp?.asImageBitmap()
    }.getOrNull()
}
