package dev.petalnet.roam.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AColor
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.petalnet.roam.data.Place
import dev.petalnet.roam.data.SavedRoute
import dev.petalnet.roam.data.Store
import dev.petalnet.roam.geo.Coordinates
import dev.petalnet.roam.geo.Gpx
import dev.petalnet.roam.geo.LatLon
import dev.petalnet.roam.geo.Route
import dev.petalnet.roam.geo.RouteMode
import dev.petalnet.roam.geo.SpeedPreset
import dev.petalnet.roam.search.Nominatim
import dev.petalnet.roam.search.SearchResult
import dev.petalnet.roam.sim.MockService
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

private enum class Tab { POINT, ROUTE }

private fun LatLon.geo() = GeoPoint(lat, lon)

private fun km(m: Double) = if (m < 1000) "%.0f m".format(m) else "%.2f km".format(m / 1000)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(incoming: LatLon?, onIncomingHandled: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val saved by store.saved.collectAsState()
    val status by MockService.status.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(Tab.POINT) }
    var picked by remember { mutableStateOf<LatLon?>(saved.history.firstOrNull()) }
    val waypoints = remember { mutableStateListOf<LatLon>() }
    var speed by remember { mutableStateOf(SpeedPreset.WALK.metersPerSecond) }
    var mode by remember { mutableStateOf(RouteMode.LOOP) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var showSaved by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<String?>(null) } // "place" or "route"
    var centerOn by remember { mutableStateOf<LatLon?>(picked) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    fun goTo(p: LatLon) {
        if (tab == Tab.ROUTE) waypoints += p else picked = p
        centerOn = p
    }

    LaunchedEffect(incoming) { incoming?.let { tab = Tab.POINT; goTo(it); onIncomingHandled() } }
    LaunchedEffect(status.error) { status.error?.let(::toast) }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        Coordinates.parse(q)?.let { goTo(it); results = emptyList(); return }
        scope.launch {
            results = runCatching { Nominatim.search(q, centerOn ?: picked) }.getOrElse { toast(it.message ?: "search failed"); emptyList() }
            if (results.isEmpty()) toast("No results")
        }
    }

    val gpx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val pts = runCatching { context.contentResolver.openInputStream(uri)!!.use(Gpx::parse) }.getOrElse { emptyList() }
        if (pts.size < 2) toast("No track, route or waypoints in that file") else {
            tab = Tab.ROUTE; waypoints.clear(); waypoints += pts; centerOn = pts.first()
            toast("Imported ${pts.size} points")
        }
    }

    Box(Modifier.fillMaxSize()) {
        OsmMap(
            picked = if (tab == Tab.POINT) picked else null,
            waypoints = if (tab == Tab.ROUTE) waypoints.toList() else emptyList(),
            loop = mode == RouteMode.LOOP,
            current = status.point.takeIf { status.running },
            centerOn = centerOn,
            onCentered = { centerOn = null },
            onTap = { p -> if (tab == Tab.ROUTE) waypoints += p else picked = p },
        )

        // Search bar
        Column(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth()) {
            Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 3.dp, shadowElevation = 3.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        query, { query = it },
                        placeholder = { Text("Search places or paste coordinates") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                    )
                    IconButton({
                        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        val p = clip?.let(Coordinates::parse)
                        if (p == null) toast("No coordinates on the clipboard") else goTo(p)
                    }) { Icon(Icons.Filled.ContentPaste, "Paste coordinates") }
                    IconButton({ showSaved = true }) { Icon(Icons.Filled.Bookmarks, "Saved") }
                    IconButton(onSetup) { Icon(Icons.Filled.Settings, "Setup") }
                }
            }
            if (results.isNotEmpty()) Card(Modifier.padding(top = 8.dp)) {
                LazyColumn {
                    items(results) { r ->
                        ListItem(
                            headlineContent = { Text(r.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { Icon(Icons.Filled.Place, null) },
                            modifier = Modifier.clickable { goTo(r.point); results = emptyList() },
                        )
                    }
                }
            }
        }

        // Control panel
        Card(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (status.running) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (status.mode) {
                                    "route" -> "Route: ${status.routeName ?: "unsaved"}" + if (status.routeFinished) " (finished)" else ""
                                    "joystick" -> "Joystick"
                                    else -> "Holding point"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text("${status.point} · ${"%.1f".format(status.speed * 3.6)} km/h", style = MaterialTheme.typography.bodySmall)
                        }
                        Button({ MockService.stop(context) }) { Icon(Icons.Filled.Stop, null); Text("Stop") }
                    }
                    HorizontalDivider()
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(tab == Tab.POINT, { tab = Tab.POINT }, SegmentedButtonDefaults.itemShape(0, 2), icon = { Icon(Icons.Filled.Place, null) }) { Text("Point") }
                    SegmentedButton(tab == Tab.ROUTE, { tab = Tab.ROUTE }, SegmentedButtonDefaults.itemShape(1, 2), icon = { Icon(Icons.Filled.Route, null) }) { Text("Route") }
                }
                when (tab) {
                    Tab.POINT -> {
                        Text(picked?.toString() ?: "Tap the map to pick a point", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ picked?.let { MockService.point(context, it) } }, enabled = picked != null) { Text("Mock here") }
                            OutlinedButton({ naming = "place" }, enabled = picked != null) { Text("Save") }
                            FilledTonalButton({
                                if (!Settings.canDrawOverlays(context)) toast("Allow Display over other apps in setup first")
                                else {
                                    if (!status.running) picked?.let { MockService.point(context, it) }
                                    MockService.joystick(context, !status.joystick)
                                }
                            }, enabled = status.running || picked != null) {
                                Icon(Icons.Filled.Gamepad, null); Text(if (status.joystick) " Hide" else " Joystick")
                            }
                        }
                    }
                    Tab.ROUTE -> {
                        val length = if (waypoints.size >= 2) Route(waypoints.toList(), mode).length else 0.0
                        Text(
                            if (waypoints.isEmpty()) "Tap the map to add waypoints, or import a GPX file"
                            else "${waypoints.size} waypoints · ${km(length)}" + if (length > 0) " · ${(length / speed / 60).toInt()} min per pass" else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SpeedPreset.entries.forEach { p ->
                                FilterChip(speed == p.metersPerSecond, { speed = p.metersPerSecond }, { Text("${p.label} ${(p.metersPerSecond * 3.6).toInt()}") })
                            }
                            FilterChip(false, { speed = (speed * 1.25).coerceAtMost(80.0) }, { Text("+") })
                            FilterChip(false, { speed = (speed / 1.25).coerceAtLeast(0.3) }, { Text("−") })
                        }
                        Text("Speed ${"%.1f".format(speed * 3.6)} km/h", style = MaterialTheme.typography.labelMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(RouteMode.ONCE to "Once", RouteMode.LOOP to "Loop", RouteMode.BACK_AND_FORTH to "Back and forth").forEach { (m, l) ->
                                FilterChip(mode == m, { mode = m }, { Text(l) })
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ MockService.route(context, waypoints.toList(), speed, mode, null) }, enabled = waypoints.size >= 2) { Text("Start") }
                            OutlinedButton({ naming = "route" }, enabled = waypoints.size >= 2) { Text("Save") }
                            OutlinedButton({ if (waypoints.isNotEmpty()) waypoints.removeAt(waypoints.lastIndex) }, enabled = waypoints.isNotEmpty()) { Text("Undo") }
                            OutlinedButton({ waypoints.clear() }, enabled = waypoints.isNotEmpty()) { Text("Clear") }
                            OutlinedButton({ gpx.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "application/octet-stream")) }) { Text("Import GPX") }
                        }
                    }
                }
            }
        }
    }

    naming?.let { kind ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(if (kind == "place") "Save place" else "Save route") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton({
                    val n = name.trim()
                    if (kind == "place") picked?.let { store.savePlace(Place(n, it)) }
                    else store.saveRoute(SavedRoute(n, waypoints.toList(), speed, mode))
                    naming = null
                }, enabled = name.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton({ naming = null }) { Text("Cancel") } },
        )
    }

    if (showSaved) ModalBottomSheet(onDismissRequest = { showSaved = false }) {
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            item { Text("Places", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp)) }
            if (saved.places.isEmpty()) item { Text("Pick a point and tap Save.", Modifier.padding(horizontal = 16.dp)) }
            items(saved.places, key = { "p" + it.name }) { p ->
                ListItem(
                    headlineContent = { Text(p.name) }, supportingContent = { Text(p.point.toString()) },
                    leadingContent = { Icon(Icons.Filled.Place, null) },
                    trailingContent = { IconButton({ store.deletePlace(p.name) }) { Icon(Icons.Filled.Delete, "Delete") } },
                    modifier = Modifier.clickable { tab = Tab.POINT; goTo(p.point); showSaved = false },
                )
            }
            item { Text("Routes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp)) }
            if (saved.routes.isEmpty()) item { Text("Build a route and tap Save.", Modifier.padding(horizontal = 16.dp)) }
            items(saved.routes, key = { "r" + it.name }) { r ->
                ListItem(
                    headlineContent = { Text(r.name) },
                    supportingContent = { Text("${r.points.size} points · ${"%.0f".format(r.speed * 3.6)} km/h · ${r.mode.name.lowercase().replace('_', ' ')}") },
                    leadingContent = { Icon(Icons.Filled.Route, null) },
                    trailingContent = { IconButton({ store.deleteRoute(r.name) }) { Icon(Icons.Filled.Delete, "Delete") } },
                    modifier = Modifier.clickable {
                        tab = Tab.ROUTE; waypoints.clear(); waypoints += r.points; speed = r.speed; mode = r.mode
                        centerOn = r.points.first(); showSaved = false
                    },
                )
            }
            item {
                Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (saved.history.isNotEmpty()) TextButton(store::clearHistory) { Text("Clear") }
                }
            }
            items(saved.history, key = { "h$it" }) { p ->
                ListItem(
                    headlineContent = { Text(p.toString()) }, leadingContent = { Icon(Icons.Filled.History, null) },
                    modifier = Modifier.clickable { tab = Tab.POINT; goTo(p); showSaved = false },
                )
            }
        }
    }
}

@Composable
private fun OsmMap(
    picked: LatLon?,
    waypoints: List<LatLon>,
    loop: Boolean,
    current: LatLon?,
    centerOn: LatLon?,
    onCentered: () -> Unit,
    onTap: (LatLon) -> Unit,
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val map = remember { mapView(context) }
    val pickMarker = remember { Marker(map).apply { setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM); title = "Picked" } }
    val nowMarker = remember {
        Marker(map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = androidx.core.content.ContextCompat.getDrawable(context, dev.petalnet.roam.R.drawable.ic_current)
            title = "Mocked location"
        }
    }
    val line = remember { Polyline(map) }
    val tap by androidx.compose.runtime.rememberUpdatedState(onTap)
    remember {
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint) = true.also { tap(LatLon(p.latitude, p.longitude)) }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        map.overlays.add(CopyrightOverlay(context))
    }

    AndroidView({ map }, Modifier.fillMaxSize()) { m ->
        m.overlays.removeAll(listOf(pickMarker, nowMarker, line))
        m.overlays.removeAll { it is Marker && it.title?.startsWith("Waypoint") == true }
        if (waypoints.isNotEmpty()) {
            line.setPoints((if (loop && waypoints.size > 2) waypoints + waypoints.first() else waypoints).map { it.geo() })
            line.outlinePaint.color = primary.toArgb()
            line.outlinePaint.strokeWidth = 8f
            m.overlays.add(line)
            waypoints.forEachIndexed { i, p ->
                m.overlays.add(Marker(m).apply { position = p.geo(); title = "Waypoint ${i + 1}"; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM) })
            }
        }
        picked?.let { pickMarker.position = it.geo(); m.overlays.add(pickMarker) }
        current?.let {
            nowMarker.position = it.geo()
            nowMarker.icon?.setTint(tertiary.toArgb())
            m.overlays.add(nowMarker)
        }
        centerOn?.let { m.controller.animateTo(it.geo(), 16.0, 600L); onCentered() }
        m.invalidate()
    }
}

private fun androidx.compose.ui.graphics.Color.toArgb() = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private fun mapView(context: Context) = MapView(context).apply {
    setTileSource(TileSourceFactory.MAPNIK)
    setMultiTouchControls(true)
    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    isTilesScaledToDpi = true
    controller.setZoom(4.0)
    controller.setCenter(GeoPoint(39.5, -96.0))
    setBackgroundColor(AColor.LTGRAY)
}
