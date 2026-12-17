package com.ridelink.app.ui.shell

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.ui.Favourite
import com.ridelink.app.ui.FavouritesDialog
import com.ridelink.app.ui.Prefs
import com.ridelink.app.ui.theme.AnswerGreen
import com.ridelink.app.ui.theme.WarnRed

/** Quick-dial favourites as big tiles. RideHub routes Dial to the phone with the SIM. */
@Composable
fun PhoneScreen(role: Role, prefs: Prefs) {
    val context = LocalContext.current
    val link by RideHub.link.collectAsStateWithLifecycle()
    val call by RideHub.call.collectAsStateWithLifecycle()
    var favourites by remember { mutableStateOf(prefs.favourites) }
    var editing by remember { mutableStateOf(false) }
    val needsRemote = role == Role.DISPLAY && link !is LinkState.Connected

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (call.status) {
                    CallStatus.ACTIVE -> "On a call"
                    CallStatus.RINGING -> "Ringing…"
                    CallStatus.IDLE -> "Phone"
                },
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f),
            )
        }
        if (needsRemote) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(WarnRed.copy(alpha = 0.18f)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.LinkOff, null, tint = WarnRed, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text("Connect the remote phone to call", style = MaterialTheme.typography.titleMedium, color = WarnRed)
            }
        }

        if (favourites.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No favourites yet — add up to ${Prefs.MAX_FAVOURITES} quick-dial contacts.",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(favourites) { f -> FavouriteTile(f) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Edit favourites", Icons.Filled.Edit, Modifier.weight(1f)) { editing = true }
            BigButton("Open dialer", Icons.Filled.Dialpad, Modifier.weight(1f)) {
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL)) }
            }
        }
    }

    if (editing) {
        FavouritesDialog(
            initial = favourites,
            onDismiss = { editing = false },
            onSave = { list -> prefs.favourites = list; favourites = prefs.favourites; editing = false },
        )
    }
}

@Composable
private fun FavouriteTile(f: Favourite) {
    Row(
        Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF1C1C1C))
            .clickable { RideHub.dispatch(Message.Dial(f.number)) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(AnswerGreen), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Call, "Call", Modifier.size(36.dp), tint = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name.ifBlank { f.number }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (f.name.isNotBlank()) {
                Text(
                    f.number, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun BigButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 72.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Icon(icon, null, Modifier.size(28.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
