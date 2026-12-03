package app.kite.launcher.ui.settings

import android.location.Location
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.kite.launcher.ui.adaptive.readableWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.kite.launcher.glance.Locator
import app.kite.launcher.glance.MapTiles
import app.kite.launcher.glance.PlaceHit
import app.kite.launcher.glance.Places
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Pick home or work as a real place: type, choose a suggestion, then check the pin on the map (drag to
 * the exact building) and save. Saves the address text plus its exact coordinates, so drive times never
 * depend on a geocoder guessing what a typed address meant.
 */
@Composable
fun AddressPicker(
    title: String,
    currentLabel: String,
    currentPlace: String,
    onSave: (label: String, lat: Double, lng: Double) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val current = remember(currentPlace) {
        currentPlace.split(',').mapNotNull { it.trim().toDoubleOrNull() }.takeIf { it.size == 2 }
            ?.let { (lat, lng) -> PlaceHit(currentLabel.substringBefore(','), currentLabel.substringAfter(',', "").trim(), lat, lng) }
    }
    var query by remember { mutableStateOf(if (current == null) currentLabel else "") }
    var results by remember { mutableStateOf<List<PlaceHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<PlaceHit?>(null) }
    var near by remember { mutableStateOf<Location?>(null) }
    LaunchedEffect(Unit) { near = Locator.current(context) }
    LaunchedEffect(query, near) {
        if (query.trim().length < 3) {
            results = emptyList()
            searched = false
            return@LaunchedEffect
        }
        delay(350) // wait for a pause in typing
        searching = true
        results = Places.search(context, query, near)
        searching = false
        searched = true
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val place = picked
            if (place == null) {
                // Tablets: a readable column in the middle; a bent foldable: one side of the fold.
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().readableWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                        IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    }
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search for a building, street or area") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            when {
                                searching -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                query.isNotEmpty() -> IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        shape = CircleShape,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
                    )
                    LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                        if (current != null && query.isBlank()) {
                            item {
                                PlaceRow(current, verified = true) { picked = current }
                                Text(
                                    "Saved and verified. Tap it to move the pin, or search for a new place.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (current == null && currentLabel.isNotBlank() && query == currentLabel && !searched && !searching) {
                            item {
                                Text(
                                    "\"$currentLabel\" isn't verified yet — pick the matching place below so drive times go to the right spot.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                                )
                            }
                        }
                        items(results) { hit -> PlaceRow(hit, verified = false) { picked = hit } }
                        if (searched && results.isEmpty() && !searching) {
                            item {
                                Text(
                                    "No matching place. Try the building or society name with the area and city, e.g. \"Prestige Towers, Indiranagar, Bengaluru\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                            // Offline, or no geocoder (many phones without Google): keep what was typed and pin it
                            // on the map by hand, starting from where you are (or the saved place).
                            val anchor = near?.let { it.latitude to it.longitude } ?: current?.let { it.lat to it.lng }
                            if (anchor != null && query.isNotBlank()) {
                                item {
                                    val typed = PlaceHit(query.trim(), "", anchor.first, anchor.second)
                                    PlaceRow(typed, verified = false) { picked = typed }
                                    Text(
                                        "Use what you typed, then drag the map to the right spot.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        if (onClear != null && (current != null || currentLabel.isNotBlank())) {
                            item {
                                OutlinedButton(onClick = { onClear(); onDismiss() }, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                                    Text("Remove ${title.lowercase()}")
                                }
                            }
                        }
                    }
                    val phoneLookup = remember { Places.phoneLookupAvailable() }
                    Text(
                        if (phoneLookup) "Search © OpenStreetMap contributors (Photon) and your phone's geocoder"
                        else "Search © OpenStreetMap contributors (Photon) · Address lookup isn't available on this phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            } else {
                ConfirmPlace(
                    start = place,
                    title = title,
                    onBack = { picked = null },
                    onSave = { hit ->
                        onSave(hit.label, hit.lat, hit.lng)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaceRow(hit: PlaceHit, verified: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        ) {
            Icon(
                if (verified) Icons.Rounded.CheckCircle else Icons.Outlined.Place,
                contentDescription = null,
                tint = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(hit.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hit.detail.isNotBlank()) {
                Text(hit.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Step 2: the pin on a map. Drag the map to put the pin exactly on the place, then save. */
@Composable
private fun ConfirmPlace(start: PlaceHit, title: String, onBack: () -> Unit, onSave: (PlaceHit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hit by remember { mutableStateOf(start) }
    var looking by remember { mutableStateOf(false) }
    var moves by remember { mutableIntStateOf(0) }
    // Phones: map above, details below. Sideways or big screens: map beside the details. A foldable folded
    // like a book has the map on one side of the fold and the details on the other; like a laptop, the map
    // on the upper half and the details on the lower half.
    val window = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val book = window.bookFold
    val table = window.tabletop
    val beside = book != null || (table == null && (window.compactHeight || (window.wide && window.landscape)))
    val map: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            PinMap(start.lat, start.lng, Modifier.fillMaxSize()) { lat, lng ->
                val moved = FloatArray(1).also { Location.distanceBetween(start.lat, start.lng, lat, lng, it) }[0]
                hit = hit.copy(lat = lat, lng = lng)
                val ticket = ++moves
                // Only re-name the place once the pin has really left the original spot.
                if (moved > 30f) {
                    scope.launch {
                        looking = true
                        delay(500)
                        if (ticket != moves) return@launch
                        val named = Places.reverse(context, lat, lng)
                        if (ticket == moves && named != null) hit = named.copy(lat = lat, lng = lng)
                        looking = false
                    }
                } else {
                    hit = start.copy(lat = lat, lng = lng)
                }
            }
            Row(Modifier.statusBarsPadding().padding(8.dp)) {
                FilledTonalIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to results") }
            }
            Text(
                "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF333333),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(Color.White.copy(alpha = 0.75f), RoundedCornerShape(topStart = 8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
    val details: @Composable (Modifier) -> Unit = { m ->
        Column(m.navigationBarsPadding().padding(20.dp)) {
            Text("Is this your ${title.lowercase().removeSuffix(" address")}?", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(hit.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (hit.detail.isNotBlank()) {
                        Text(hit.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (looking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Text(
                "Drag the map so the pin sits on the right building.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = { onSave(hit) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Save ${title.lowercase().removeSuffix(" address")}")
            }
        }
    }
    when {
        book != null -> Row(Modifier.fillMaxSize()) {
            map(Modifier.fillMaxHeight().width(with(density) { book.left.toDp() }))
            androidx.compose.foundation.layout.Spacer(Modifier.width(with(density) { (book.right - book.left).toDp() } + 16.dp))
            details(Modifier.weight(1f).statusBarsPadding().verticalScroll(rememberScrollState()))
        }
        beside -> Row(Modifier.fillMaxSize()) {
            map(Modifier.weight(1f).fillMaxHeight())
            androidx.compose.material3.VerticalDivider()
            details(Modifier.width(380.dp).fillMaxHeight().statusBarsPadding().verticalScroll(rememberScrollState()))
        }
        table != null -> Column(Modifier.fillMaxSize()) {
            map(Modifier.fillMaxWidth().height(with(density) { table.top.toDp() }))
            androidx.compose.foundation.layout.Spacer(Modifier.height(with(density) { (table.bottom - table.top).toDp() } + 8.dp))
            details(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()))
        }
        else -> Column(Modifier.fillMaxSize()) {
            map(Modifier.weight(1f).fillMaxWidth())
            HorizontalDivider()
            details(Modifier.readableWidth())
        }
    }
}

/**
 * A small draggable OpenStreetMap with a fixed pin in the middle. [onMoved] gets the pin's coordinates
 * whenever a drag or zoom ends.
 */
@Composable
private fun PinMap(lat: Double, lng: Double, modifier: Modifier, onMoved: (Double, Double) -> Unit) {
    var zoom by remember { mutableIntStateOf(17) }
    // The map centre in tile units at the current zoom.
    var cx by remember { mutableStateOf(lonToTile(lng, 17)) }
    var cy by remember { mutableStateOf(latToTile(lat, 17)) }
    val tiles = remember { mutableStateMapOf<String, ImageBitmap>() }
    var viewSize by remember { mutableStateOf(Size.Zero) }
    val pin = MaterialTheme.colorScheme.primary
    val tileDp = 200.dp

    fun report() = onMoved(tileToLat(cy, zoom), tileToLon(cx, zoom))

    val density = androidx.compose.ui.platform.LocalDensity.current
    // Tiles are drawn around the centre and run past the edges; clip so they stop at the map's box.
    Box(modifier.clipToBounds().background(Color(0xFFE8E4DC))) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(zoom) {
                    val tilePx = tileDp.toPx()
                    detectDragGestures(onDragEnd = { report() }) { change, drag ->
                        change.consume()
                        cx -= drag.x / tilePx
                        cy -= drag.y / tilePx
                    }
                }
                .pointerInput(zoom) {
                    detectTapGestures(onDoubleTap = {
                        if (zoom < 19) {
                            zoom += 1
                            cx *= 2.0
                            cy *= 2.0
                            report()
                        }
                    })
                },
        ) {
            val tilePx = tileDp.toPx()
            val n = 1 shl zoom
            val x0 = floor(cx - size.width / 2f / tilePx).toInt()
            val x1 = floor(cx + size.width / 2f / tilePx).toInt()
            val y0 = floor(cy - size.height / 2f / tilePx).toInt().coerceAtLeast(0)
            val y1 = floor(cy + size.height / 2f / tilePx).toInt().coerceAtMost(n - 1)
            for (tx in x0..x1) for (ty in y0..y1) {
                val left = ((tx - cx) * tilePx + size.width / 2f).toFloat()
                val top = ((ty - cy) * tilePx + size.height / 2f).toFloat()
                val img = tiles["$zoom/$tx/$ty"] ?: MapTiles.cached(zoom, tx, ty)
                if (img != null) {
                    drawImage(
                        img,
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1),
                    )
                }
            }
            // The pin: a drop with its tip on the exact spot, and a little shadow.
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = 14.dp.toPx()
            drawOval(Color.Black.copy(alpha = 0.25f), topLeft = Offset(c.x - r * 0.6f, c.y - r * 0.22f), size = Size(r * 1.2f, r * 0.44f))
            val head = Offset(c.x, c.y - r * 2.4f)
            val drop = Path().apply {
                moveTo(c.x, c.y)
                cubicTo(c.x - r * 0.35f, c.y - r * 0.9f, head.x - r, head.y + r * 0.55f, head.x - r, head.y)
                cubicTo(head.x - r, head.y - r * 1.35f, head.x + r, head.y - r * 1.35f, head.x + r, head.y)
                cubicTo(head.x + r, head.y + r * 0.55f, c.x + r * 0.35f, c.y - r * 0.9f, c.x, c.y)
                close()
            }
            drawPath(drop, pin)
            drawCircle(Color.White, r * 0.4f, head)
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
        ) {
            FilledTonalIconButton(onClick = {
                if (zoom < 19) {
                    zoom += 1; cx *= 2.0; cy *= 2.0; report()
                }
            }) { Icon(Icons.Rounded.Add, contentDescription = "Zoom in") }
            FilledTonalIconButton(onClick = {
                if (zoom > 12) {
                    zoom -= 1; cx /= 2.0; cy /= 2.0; report()
                }
            }) { Icon(Icons.Rounded.Remove, contentDescription = "Zoom out") }
        }
    }
    // Load visible tiles (and keep loading as the map moves).
    val tileKeys = remember(zoom, floor(cx * 2).toInt(), floor(cy * 2).toInt(), viewSize) {
        if (viewSize == Size.Zero) emptyList()
        else {
            // Only the tiles on screen, plus a half-tile margin.
            val tilePx = with(density) { tileDp.toPx() }
            val hx = viewSize.width / 2f / tilePx + 0.5f
            val hy = viewSize.height / 2f / tilePx + 0.5f
            (floor(cx - hx).toInt()..floor(cx + hx).toInt()).flatMap { tx ->
                (floor(cy - hy).toInt()..floor(cy + hy).toInt()).map { ty -> Triple(zoom, tx, ty) }
            }
        }
    }
    LaunchedEffect(tileKeys) {
        tileKeys.forEach { (z, x, y) ->
            val key = "$z/$x/$y"
            if (tiles[key] == null) launch { MapTiles.load(z, x, y)?.let { tiles[key] = it } }
        }
    }
}

private fun lonToTile(lon: Double, z: Int) = (lon + 180.0) / 360.0 * (1 shl z)

private fun latToTile(lat: Double, z: Int): Double {
    val r = Math.toRadians(lat)
    return (1.0 - ln(tan(r) + 1.0 / kotlin.math.cos(r)) / PI) / 2.0 * (1 shl z)
}

private fun tileToLon(x: Double, z: Int) = x / (1 shl z) * 360.0 - 180.0

private fun tileToLat(y: Double, z: Int) = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y / (1 shl z)))))
