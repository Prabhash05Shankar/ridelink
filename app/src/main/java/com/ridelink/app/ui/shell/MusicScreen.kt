package com.ridelink.app.ui.shell

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.MediaAction
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.media.NowPlayingArt
import com.ridelink.app.ui.theme.Amber

/** Full now-playing: big art, title/artist, giant transport controls, shortcuts to music apps. */
@Composable
fun MusicScreen() {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (landscape) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            AlbumArt(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TrackInfo(TextAlign.Start)
                Transport()
                MusicApps()
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AlbumArt(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
            }
            TrackInfo(TextAlign.Center)
            Transport()
            MusicApps()
        }
    }
}

@Composable
private fun AlbumArt(modifier: Modifier) {
    val art by NowPlayingArt.bitmap.collectAsStateWithLifecycle()
    val image = remember(art) { art?.asImageBitmap() }
    Box(
        modifier.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, "Album art", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.MusicNote, null, Modifier.size(120.dp), tint = Amber)
        }
    }
}

@Composable
private fun TrackInfo(align: TextAlign) {
    val media by RideHub.media.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth()) {
        Text(
            media?.title ?: "Nothing playing", style = MaterialTheme.typography.headlineMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = Modifier.fillMaxWidth(),
        )
        val sub = listOfNotNull(media?.artist, media?.sourceApp).joinToString(" · ")
        if (sub.isNotEmpty()) {
            Text(
                sub, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Transport() {
    val media by RideHub.media.collectAsStateWithLifecycle()
    val playing = media?.playing == true
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = { RideHub.dispatch(Message.Media(MediaAction.PREVIOUS)) }, modifier = Modifier.size(96.dp)) {
            Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(56.dp))
        }
        FilledIconButton(onClick = { RideHub.dispatch(Message.Media(MediaAction.TOGGLE)) }, modifier = Modifier.size(120.dp)) {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(72.dp))
        }
        FilledTonalIconButton(onClick = { RideHub.dispatch(Message.Media(MediaAction.NEXT)) }, modifier = Modifier.size(96.dp)) {
            Icon(Icons.Filled.SkipNext, "Next", Modifier.size(56.dp))
        }
    }
}

/** Row of installed music players; tap opens the app to pick something to play. */
@Composable
private fun MusicApps() {
    val context = LocalContext.current
    val apps = rememberMusicApps()
    if (apps.isEmpty()) return
    LazyRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        items(apps, key = { it.packageName }) { app ->
            Column(
                Modifier.width(104.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1C))
                    .clickable { launchApp(context, app.packageName) }.padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(app.icon, null, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
                Text(
                    app.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
