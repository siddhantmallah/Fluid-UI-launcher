package app.kite.launcher.ui.wallpaper

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.VideoWallpapers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal val TileShape = RoundedCornerShape(20.dp)
internal const val TILE_ASPECT = 0.6f

/** Material You colours for the tinted designs (the wallpaper-based palette when the phone has one). */
@Composable
private fun rememberYouColors(): YouColors {
    val context = LocalContext.current
    val theme = MaterialTheme.colorScheme
    val scheme = if (Build.VERSION.SDK_INT >= 31) remember { dynamicLightColorScheme(context) } else theme
    return remember(scheme.primary, scheme.secondary, scheme.tertiary) {
        YouColors(scheme.primary.toArgb(), scheme.secondary.toArgb(), scheme.tertiary.toArgb())
    }
}

/**
 * The wallpaper picker: original art painted on the phone in several styles, day & night pairs, free featured
 * photos from Wikimedia Commons, the user's own photo and video wallpapers. Picking one opens a full-screen
 * preview to apply it — for both themes, or only for light or dark mode.
 *
 * [onPickPhoto] is no longer called: the picker opens the photo picker itself, so a gallery photo gets the same
 * preview (and light/dark choice) as everything else. Kept so hosts don't need to change.
 */
@Composable
fun WallpaperPicker(onDismiss: () -> Unit, @Suppress("UNUSED_PARAMETER") onPickPhoto: () -> Unit) {
    val you = rememberYouColors()
    var category by rememberSaveable { mutableStateOf(Category.Material) }
    var preview by remember { mutableStateOf<WallpaperItem?>(null) }
    // Keeps the last item while the preview fades out.
    var shown by remember { mutableStateOf<WallpaperItem?>(null) }
    if (preview != null) shown = preview

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) preview = UserPhotoItem(uri)
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) preview = VideoItem(uri)
    }
    val openGallery = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val openVideos = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

    BackHandler { if (preview != null) preview = null else onDismiss() }

    // Status bar icons dark on the light grid, light over a preview; put back as they were on close.
    val view = androidx.compose.ui.platform.LocalView.current
    val activity = androidx.activity.compose.LocalActivity.current
    val lightUi = MaterialTheme.colorScheme.surface.luminance() > 0.5f && preview == null
    androidx.compose.runtime.DisposableEffect(activity, lightUi) {
        val controller = activity?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val oldStatus = controller?.isAppearanceLightStatusBars
        val oldNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = lightUi
        controller?.isAppearanceLightNavigationBars = lightUi
        app.kite.launcher.ui.BarOverride.light.value = lightUi
        onDispose {
            app.kite.launcher.ui.BarOverride.light.value = null
            controller?.isAppearanceLightStatusBars = oldStatus ?: false
            controller?.isAppearanceLightNavigationBars = oldNav ?: false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
                Text(
                    "Wallpapers",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp),
                )
                CategoryRow(category) { category = it }
                DayNightCard()
                Crossfade(targetState = category, animationSpec = tween(220), label = "category") { cat ->
                    when (cat) {
                        Category.Photos -> PhotoGrid(onPickPhoto = openGallery, onOpen = { preview = PhotoItem(it) })
                        Category.DayNight -> PairGrid(you, onOpen = { preview = PairItem(it) })
                        Category.Video -> VideoGrid(onPickVideo = openVideos, onOpen = { preview = it })
                        else -> ArtGrid(cat, you, onPickPhoto = openGallery, onOpen = { preview = ArtItem(it) })
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = preview != null,
            enter = fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.97f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.98f),
        ) {
            shown?.let { item ->
                PreviewScreen(item, you, onClose = { preview = null }, onApplied = onDismiss)
            }
        }
    }
}

@Composable
private fun CategoryRow(selected: Category, onSelect: (Category) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        items(Category.entries.toList()) { cat ->
            val isOn = cat == selected
            val bg by animateColorAsState(
                if (isOn) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, tween(180), label = "pill",
            )
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, if (isOn) Color.Transparent else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { onSelect(cat) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    cat.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isOn) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun LazyGridScope.header(text: String, top: Boolean = true) {
    item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
        Text(
            text,
            style = if (top) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
            color = if (top) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = if (top) 4.dp else 16.dp, bottom = 4.dp),
        )
    }
}

internal fun LazyGridScope.bottomSpace() {
    item(span = { GridItemSpan(maxLineSpan) }, contentType = "space") {
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
internal fun WallpaperGrid(content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
        content = content,
    )
}

@Composable
private fun ArtGrid(category: Category, you: YouColors, onPickPhoto: () -> Unit, onOpen: (ArtDesign) -> Unit) {
    val designs = remember(category) { artIn(category) }
    WallpaperGrid {
        header(category.blurb)
        item(contentType = "photo") { YourPhotoTile(onPickPhoto) }
        items(designs, key = { it.id }, contentType = { "art" }) { d -> ArtTile(d, you) { onOpen(d) } }
        bottomSpace()
    }
}

@Composable
internal fun Tile(onClick: () -> Unit, label: String, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(TILE_ASPECT)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = label, onClick = onClick),
        content = content,
    )
}

/** An image that fades in once, when it arrives. */
@Composable
internal fun FadeInImage(image: ImageBitmap?, description: String?) {
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, tween(280), label = "fade")
    if (image != null) {
        Image(
            image, description,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        )
    }
}

@Composable
private fun ArtTile(design: ArtDesign, you: YouColors, onClick: () -> Unit) {
    val context = LocalContext.current
    val key = remember(design.id, you) { Thumbs.artKey(context, design, you) }
    val image by produceState(Thumbs.peek(key), key) {
        if (value == null) value = Thumbs.art(context, design, you)
    }
    Tile(onClick, design.name) { FadeInImage(image, design.name) }
}

@Composable
private fun YourPhotoTile(onPickPhoto: () -> Unit) {
    Tile(onPickPhoto, "Your photo") {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(14.dp))
            Text("Your photo", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text("From your gallery", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PhotoGrid(onPickPhoto: () -> Unit, onOpen: (CommonsPhoto) -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var sections by remember { mutableStateOf(CommonsPhotos.lastSections) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        if (sections != null && attempt == 0) return@LaunchedEffect
        failed = false
        val loaded = CommonsPhotos.sections(context, force = attempt > 0)
        if (loaded != null) sections = loaded else failed = sections == null
    }
    val loadedSections = sections
    when {
        loadedSections != null -> WallpaperGrid {
            header(Category.Photos.blurb)
            item(contentType = "photo") { YourPhotoTile(onPickPhoto) }
            loadedSections.forEach { section ->
                header(section.title, top = false)
                items(section.photos, key = { section.title + it.key }, contentType = { "commons" }) { p -> PhotoTile(p) { onOpen(p) } }
            }
            bottomSpace()
        }
        failed -> Column(
            Modifier.fillMaxSize().padding(horizontal = 40.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
            Text("You're offline", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(
                "Photos come from Wikimedia Commons and need a connection. The original art in the other tabs works offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { attempt++ }) { Text("Try again") }
            Spacer(Modifier.height(48.dp))
        }
        else -> WallpaperGrid {
            header("Finding featured photos…")
            items(6) { Box(Modifier.fillMaxWidth().aspectRatio(TILE_ASPECT).clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) }
        }
    }
}

@Composable
private fun PhotoTile(photo: CommonsPhoto, onClick: () -> Unit) {
    val context = LocalContext.current
    val image by produceState(Thumbs.peek(photo.key + "-t"), photo.key) {
        if (value == null) value = CommonsPhotos.thumbnail(context, photo)
    }
    Tile(onClick, photo.title) { FadeInImage(image, photo.title) }
}

/** A faint home screen over the preview: clock, date, a row of icons and a search bar. */
@Composable
private fun MockHome(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = remember { LocalDateTime.now() }
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val time = remember(now, is24) { now.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm")) }
    // In the phone's own order ("Thursday, 3 December" or "Thursday, December 3"), like the home clock.
    val date = remember(now) {
        val locale = context.resources.configuration.locales[0]
        now.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale))
    }
    val shadow = Shadow(Color.Black.copy(alpha = 0.3f), blurRadius = 16f)
    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Spacer(Modifier.height(56.dp))
        Text(
            time,
            color = Color.White,
            style = TextStyle(fontSize = 76.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp, shadow = shadow),
            modifier = Modifier.padding(horizontal = 28.dp),
        )
        Text(
            date,
            color = Color.White.copy(alpha = 0.92f),
            style = MaterialTheme.typography.titleMedium.copy(shadow = shadow),
            modifier = Modifier.padding(horizontal = 30.dp),
        )
    }
}

@Composable
private fun MockDock() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(4) {
                Box(
                    Modifier.size(54.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.24f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier.fillMaxWidth().height(50.dp).clip(CircleShape)
                .background(Color.White.copy(alpha = 0.2f))
                .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
        )
    }
}

@Composable
private fun PreviewScreen(item: WallpaperItem, you: YouColors, onClose: () -> Unit, onApplied: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    // Pairs: which version is on show (starts with the one the phone would use now).
    var showNight by remember(item) { mutableStateOf(WallpaperStore.isNight(context)) }
    // What applying sets: always, or only light / dark mode. Pairs set both sides themselves.
    var useFor by remember(item) { mutableStateOf(WallpaperStore.UseFor.Both) }

    // The low-res thumbnail shows at once; the sharp picture fades in over it.
    val thumb = remember(item, showNight) {
        when (item) {
            is ArtItem -> Thumbs.peek(Thumbs.artKey(context, item.design, you))
            is PairItem -> Thumbs.peek(Thumbs.artKey(context, item.pair.variant(showNight), you))
            is PhotoItem -> Thumbs.peek(item.photo.key + "-t")
            is UserPhotoItem, is VideoItem -> null
        }
    }
    // Art: render the full-size picture(s) now, so applying is instant. Never throws.
    val artJob = remember(item) {
        (item as? ArtItem)?.let { a -> scope.async { runCatching { ArtFull.prepare(context, a.design, you) }.getOrNull() } }
    }
    val dayJob = remember(item) {
        (item as? PairItem)?.let { p -> scope.async { runCatching { ArtFull.prepare(context, p.pair.day, you) }.getOrNull() } }
    }
    val nightJob = remember(item) {
        // After the day one, so the two renders don't compete.
        (item as? PairItem)?.let { p -> scope.async { dayJob?.await(); runCatching { ArtFull.prepare(context, p.pair.night, you) }.getOrNull() } }
    }
    DisposableEffect(artJob, dayJob, nightJob) { onDispose { artJob?.cancel(); dayJob?.cancel(); nightJob?.cancel() } }
    val sharp by produceState<ImageBitmap?>(null, item, showNight) {
        value = null
        value = when (item) {
            is ArtItem -> artJob?.await()?.image
            is PairItem -> (if (showNight) nightJob else dayJob)?.await()?.image
            is PhotoItem -> CommonsPhotos.preview(context, item.photo)
            is UserPhotoItem -> decodeScreenSized(context, item.uri)
            is VideoItem -> null
        }
    }

    var chrome by remember { mutableStateOf(true) }
    var applying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Once applying starts it finishes: back is swallowed rather than half-cancelling the change.
    BackHandler(enabled = applying) { }

    fun apply(alsoLock: Boolean) {
        if (applying) return
        applying = true
        error = null
        scope.launch {
            val appContext = context.applicationContext
            val target = useFor
            var failure: String? = null
            val ok = runCatching {
                when (item) {
                    is ArtItem -> {
                        val ready = artJob?.await()
                        ready != null && WallpaperStore.useFor(appContext, Uri.fromFile(ready.file), target, alsoLock)
                    }
                    is PairItem -> {
                        val day = dayJob?.await()
                        val night = nightJob?.await()
                        day != null && night != null &&
                            WallpaperStore.usePair(appContext, Uri.fromFile(day.file), Uri.fromFile(night.file), alsoLock)
                    }
                    is PhotoItem -> {
                        val file = CommonsPhotos.downloadFull(appContext, item.photo)
                        file != null && WallpaperStore.useFor(appContext, Uri.fromFile(file), target, alsoLock).also { file.delete() }
                    }
                    is UserPhotoItem -> WallpaperStore.useFor(appContext, item.uri, target, alsoLock)
                    is VideoItem -> when (VideoWallpapers.save(appContext, item.uri, target)) {
                        null -> {
                            if (VideoWallpapers.isActive(appContext)) {
                                // Already our live wallpaper: the engine switches to the new video by itself.
                                SystemActions.toast(appContext, "Video wallpaper updated")
                            } else if (!VideoWallpapers.requestApply(context)) {
                                failure = "This phone doesn't support live wallpapers."
                            }
                            failure == null
                        }
                        VideoWallpapers.Failure.TooBig -> {
                            failure = "That video is too big. Pick one under 400 MB."
                            false
                        }
                        VideoWallpapers.Failure.Unreadable -> {
                            failure = "Couldn't read that video. Try another one."
                            false
                        }
                    }
                }
            }.getOrDefault(false)
            applying = false
            when {
                !ok -> error = failure ?: when (item) {
                    is PhotoItem -> "Couldn't download the photo. Check your connection and try again."
                    is UserPhotoItem -> "Couldn't read that picture. Try another one."
                    else -> "Couldn't set the wallpaper. Please try again."
                }
                // One side of a pair: back to the grid so the other side can be picked; the card shows both.
                item !is PairItem && item !is VideoItem && target != WallpaperStore.UseFor.Both -> {
                    val now = if (WallpaperStore.isNight(appContext)) WallpaperStore.UseFor.Dark else WallpaperStore.UseFor.Light
                    val mode = if (target == WallpaperStore.UseFor.Light) "light" else "dark"
                    SystemActions.toast(
                        appContext,
                        if (target == now) "Set for $mode mode" else "Saved for $mode mode. It shows when your phone switches to $mode mode.",
                    )
                    onClose()
                }
                else -> onApplied()
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!applying) chrome = !chrome },
    ) {
        if (item is VideoItem) {
            VideoPreview(item.uri, Modifier.fillMaxSize())
        } else {
            if (thumb != null) Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            FadeInImage(sharp, null)
        }

        // Mock home screen and controls, hidden with a tap to see the picture alone.
        AnimatedVisibility(chrome, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize()) {
                MockHome(Modifier.graphicsLayer { alpha = 0.9f })
                Box(
                    Modifier.fillMaxWidth().height(140.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))),
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(8.dp)
                        .clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.78f)))),
                ) {
                    Spacer(Modifier.height(40.dp))
                    MockDock()
                    Spacer(Modifier.height(28.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                        PreviewDetails(item, onLink = { url -> runCatching { uriHandler.openUri(url) } })
                        Spacer(Modifier.height(14.dp))
                        if (item is PairItem) {
                            DayNightSwitch(showNight, enabled = !applying) { showNight = it }
                        } else {
                            UseForRow(useFor, enabled = !applying) { useFor = it }
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.fillMaxWidth().height(114.dp), contentAlignment = Alignment.Center) {
                            if (applying) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        when (item) {
                                            is PhotoItem -> "Downloading and setting…"
                                            is VideoItem -> "Preparing the video…"
                                            else -> "Setting wallpaper…"
                                        },
                                        color = Color.White, style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                            } else if (item is VideoItem) {
                                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { apply(alsoLock = false) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF111111)),
                                        modifier = Modifier.fillMaxWidth().height(52.dp),
                                    ) { Text("Set video wallpaper", style = MaterialTheme.typography.labelLarge) }
                                    Text(
                                        "Android shows its own preview next. Tap Set wallpaper there to finish.",
                                        color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            } else {
                                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { apply(alsoLock = false) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF111111)),
                                        modifier = Modifier.fillMaxWidth().height(52.dp),
                                    ) { Text("Set on home", style = MaterialTheme.typography.labelLarge) }
                                    OutlinedButton(
                                        onClick = { apply(alsoLock = true) },
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                        modifier = Modifier.fillMaxWidth().height(52.dp),
                                    ) { Text("Home and lock screen", style = MaterialTheme.typography.labelLarge) }
                                }
                            }
                        }
                        error?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
    }
}

@Composable
private fun PreviewDetails(item: WallpaperItem, onLink: (String) -> Unit) {
    when (item) {
        is ArtItem -> {
            Text(item.design.name, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                "Original art · ${item.design.category.label} · made on this phone",
                color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyMedium,
            )
        }
        is PairItem -> {
            Text(item.pair.name, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                "Original art · switches with your phone's dark mode",
                color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyMedium,
            )
        }
        is UserPhotoItem -> {
            Text("Your photo", color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
        is VideoItem -> {
            Text(if (item.saved) "Your video wallpaper" else "Your video", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                "Plays muted and looping, and pauses when it's out of sight",
                color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyMedium,
            )
        }
        is PhotoItem -> {
            val p = item.photo
            Text(p.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                "Photo: ${p.artist}",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val linkStyle = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.Underline)
                val licenceUrl = p.licenseUrl
                Text(
                    p.license,
                    color = Color.White.copy(alpha = 0.72f),
                    style = if (licenceUrl != null) linkStyle else MaterialTheme.typography.bodySmall,
                    modifier = if (licenceUrl != null) Modifier.clickable { onLink(licenceUrl) } else Modifier,
                )
                Text("  ·  ", color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.bodySmall)
                val page = p.pageUrl
                Text(
                    "Wikimedia Commons",
                    color = Color.White.copy(alpha = 0.72f),
                    style = if (page != null) linkStyle else MaterialTheme.typography.bodySmall,
                    modifier = if (page != null) Modifier.clickable { onLink(page) } else Modifier,
                )
            }
        }
    }
}
