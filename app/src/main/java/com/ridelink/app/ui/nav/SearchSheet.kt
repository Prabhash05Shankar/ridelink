package com.ridelink.app.ui.nav

import com.ridelink.app.ui.ImmersiveDialog
import androidx.compose.ui.platform.LocalContext

import androidx.compose.material.icons.filled.Map

import androidx.compose.material.icons.automirrored.filled.ArrowBack

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.SolidColor

import androidx.compose.foundation.text.BasicTextField

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Message
import com.ridelink.app.core.Place
import com.ridelink.app.core.PlaceCategory
import com.ridelink.app.core.RideHub
import com.ridelink.app.ui.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private sealed interface SearchUi {
    data object Empty : SearchUi
    data object Loading : SearchUi
    data class Results(val places: List<Place>) : SearchUi
    data class Failed(val message: String) : SearchUi
}

private enum class Saved { HOME, WORK }

/**
 * Full-screen "Where to?" sheet. Picking anything dispatches [Message.Navigate] through
 * [NavCommands] (RideHub routes it to whichever phone navigates) and closes the sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchSheet(prefs: Prefs, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val fix by RideHub.location.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var ui by remember { mutableStateOf<SearchUi>(SearchUi.Empty) }
    var job by remember { mutableStateOf<Job?>(null) }
    var home by remember { mutableStateOf(prefs.home) }
    var work by remember { mutableStateOf(prefs.work) }
    var editing by remember { mutableStateOf<Saved?>(null) }

    fun navigate(cmd: Message.Navigate) {
        keyboard?.hide()
        NavCommands.go(cmd)
        onDismiss()
    }

    fun search(text: String, debounce: Boolean) {
        job?.cancel()
        val q = text.trim()
        if (q.length < 2) { ui = SearchUi.Empty; return }
        job = scope.launch {
            if (debounce) delay(600)
            val port = RideHub.placeSearch
            if (port == null) { ui = SearchUi.Failed("Search isn't available right now"); return@launch }
            ui = SearchUi.Loading
            ui = try {
                SearchUi.Results(port.search(q, RideHub.location.value?.point, null).take(6))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchUi.Failed("Couldn't search — check the internet connection")
            }
        }
    }

    fun goSaved(which: Saved) {
        val saved = if (which == Saved.HOME) home else work
        if (saved.isBlank()) { editing = which; return }
        val label = if (which == Saved.HOME) "Home" else "Work"
        val point = GeoPoint.parse(saved)
        navigate(Message.Navigate(query = point?.toString() ?: saved, label = label))
    }

    fun openInGoogle(dest: String) {
        keyboard?.hide()
        NavCommands.openInGoogleMaps(context, dest)
        onDismiss()
    }

    fun goCategory(label: String, category: String) =
        navigate(Message.Navigate(query = label, label = label, category = category))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialog()
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Google-Maps-style slim pill: back arrow, text, clear. Searching is live (debounced) or via the IME key.
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF202124)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(26.dp))
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it; search(it, debounce = true) },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = Color.White),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); search(query, debounce = false) }),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Search here", style = MaterialTheme.typography.titleMedium, color = Color(0xFF9AA0A6))
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = ""; search("", debounce = false) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, "Clear", Modifier.size(24.dp))
                    }
                }
            }

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickChip("Home", Icons.Filled.Home, onClick = { goSaved(Saved.HOME) }, onLongClick = { editing = Saved.HOME })
                QuickChip("Work", Icons.Filled.Work, onClick = { goSaved(Saved.WORK) }, onLongClick = { editing = Saved.WORK })
                QuickChip("Fuel", Icons.Filled.LocalGasStation, onClick = { goCategory("Fuel", PlaceCategory.FUEL) })
                QuickChip("Food", Icons.Filled.Restaurant, onClick = { goCategory("Food", PlaceCategory.FOOD) })
                QuickChip("Hospital", Icons.Filled.LocalHospital, onClick = { goCategory("Hospital", PlaceCategory.HOSPITAL) })
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val s = ui) {
                    SearchUi.Empty -> Hint("Type a place, or long-press Home / Work to set them")
                    SearchUi.Loading -> CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(24.dp).size(48.dp))
                    is SearchUi.Failed -> Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.message, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { search(query, debounce = false) }, modifier = Modifier.heightIn(min = 64.dp)) {
                            Text("Try again", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    is SearchUi.Results -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (s.places.isEmpty()) item { Hint("No results for \"${query.trim()}\"") }
                        itemsIndexed(s.places) { _, p ->
                            ResultRow(
                                p, fix?.point?.let { formatDistance(distanceM(it, p.point)) },
                                onClick = { navigate(Message.Navigate(query = p.point.toString(), label = p.label)) },
                                onGoogleMaps = { openInGoogle(p.point.toString()) },
                            )
                        }
                        item { GoogleMapsSearchRow(query.trim()) { openInGoogle(query.trim()) } }
                    }
                }
            }
        }
    }

    editing?.let { which ->
        SavedPlaceDialog(
            title = if (which == Saved.HOME) "Home address" else "Work address",
            initial = if (which == Saved.HOME) home else work,
            onDismiss = { editing = null },
            onSave = { v ->
                if (which == Saved.HOME) { prefs.home = v; home = prefs.home } else { prefs.work = v; work = prefs.work }
                editing = null
            },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(8.dp),
    )
}

@Composable
private fun ResultRow(p: Place, distance: String?, onClick: () -> Unit, onGoogleMaps: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            p.detail?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (distance != null) {
            Spacer(Modifier.width(8.dp))
            Text(distance, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        GoogleMapsButton(onClick = onGoogleMaps, modifier = Modifier.padding(start = 6.dp), size = 56.dp)
    }
}

@Composable
private fun GoogleMapsSearchRow(query: String, onClick: () -> Unit) {
    if (query.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Map, null, tint = Color(0xFF8AB4F8), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "Search \"$query\" in Google Maps", style = MaterialTheme.typography.titleMedium,
            color = Color(0xFF8AB4F8), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickChip(label: String, icon: ImageVector, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Row(
        Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun SavedPlaceDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ImmersiveDialog(); Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                placeholder = { Text("Address, place or lat,lng") },
                textStyle = MaterialTheme.typography.titleMedium,
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Great-circle distance in metres. */
internal fun distanceM(a: GeoPoint, b: GeoPoint): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2) * sin(dLng / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}
