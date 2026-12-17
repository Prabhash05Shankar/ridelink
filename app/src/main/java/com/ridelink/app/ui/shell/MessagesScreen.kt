package com.ridelink.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.notify.RideNotificationListener
import com.ridelink.app.ui.theme.Amber

/** All live notifications, newest first, each with a glove-size dismiss. */
@Composable
fun MessagesScreen(role: Role) {
    val context = LocalContext.current
    val notifications by RideHub.notifications.collectAsStateWithLifecycle()
    val listenerOn by RideNotificationListener.connected.collectAsStateWithLifecycle()
    val now = rememberNow(30_000L)

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Messages", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (notifications.isNotEmpty()) {
                BigButton("Clear all", Icons.Filled.ClearAll) { notifications.forEach(RideHub::dismissNotification) }
            }
        }
        // On SOLO the messages come from this phone, so it needs notification access.
        if (role == Role.SOLO && !listenerOn && !RideNotificationListener.isGranted(context)) {
            BigButton("Allow notification access", Icons.Filled.NotificationsActive, Modifier.fillMaxWidth()) {
                runCatching { context.startActivity(RideNotificationListener.settingsIntent()) }
            }
        }
        if (notifications.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.NotificationsNone, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.outline)
                    Text("No new messages", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notifications, key = { "${it.postedAt}|${it.app}|${it.title}|${it.text}" }) { n -> MessageRow(n, now) }
            }
        }
    }
}

@Composable
private fun MessageRow(n: Message.RideNotification, now: Long) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n.app, style = MaterialTheme.typography.labelMedium, color = Amber, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                Text(
                    "  ·  ${relativeTime(n.postedAt, now)}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline, maxLines = 1,
                )
            }
            Text(n.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (n.text.isNotBlank()) {
                Text(
                    n.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { RideHub.dismissNotification(n) }, modifier = Modifier.size(80.dp)) {
            Icon(Icons.Filled.Close, "Dismiss", Modifier.size(40.dp))
        }
    }
}

/** "now", "5 min", "2 h", "3 d". Clocks of the two phones may differ a little; negative counts as now. */
internal fun relativeTime(postedAt: Long, now: Long): String {
    val mins = (now - postedAt) / 60_000
    return when {
        mins < 1 -> "now"
        mins < 60 -> "$mins min"
        mins < 24 * 60 -> "${mins / 60} h"
        else -> "${mins / (24 * 60)} d"
    }
}
