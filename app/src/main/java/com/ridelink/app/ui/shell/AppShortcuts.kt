package com.ridelink.app.ui.shell

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An installed app we can launch from the dashboard, with its real launcher icon. */
data class AppShortcut(val packageName: String, val label: String, val icon: ImageBitmap)

internal const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

/** Music players offered as shortcuts when installed. Keep in sync with the manifest's <queries>. */
internal val MUSIC_APP_PACKAGES = listOf(
    "com.google.android.apps.youtube.music", // YouTube Music
    "com.spotify.music",                     // Spotify
    "com.jio.media.jiobeats",                // JioSaavn
    "com.gaana",                             // Gaana
    "com.bsbportal.music",                   // Wynk
    "com.amazon.mp3",                        // Amazon Music
    "com.apple.android.music",               // Apple Music
)

private const val ICON_PX = 144

/** Null when [pkg] isn't installed or has no launcher activity. Decodes the icon: call off the main thread. */
internal fun loadShortcut(context: Context, pkg: String): AppShortcut? = runCatching {
    val pm = context.packageManager
    if (pm.getLaunchIntentForPackage(pkg) == null) return null
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION") pm.getApplicationInfo(pkg, 0)
    }
    AppShortcut(
        packageName = pkg,
        label = pm.getApplicationLabel(info).toString(),
        icon = pm.getApplicationIcon(info).toBitmap(ICON_PX, ICON_PX).asImageBitmap(),
    )
}.getOrNull()

/** Opens [pkg]'s launcher activity; false if it can't be started. */
internal fun launchApp(context: Context, pkg: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
    return runCatching { context.startActivity(intent) }.isSuccess
}

/** Installed apps among [packages] (in that order), loaded once in the background. */
@Composable
internal fun rememberInstalledApps(packages: List<String>): List<AppShortcut> {
    val context = LocalContext.current.applicationContext
    val apps by produceState(emptyList<AppShortcut>(), packages) {
        value = withContext(Dispatchers.IO) { packages.mapNotNull { loadShortcut(context, it) } }
    }
    return apps
}

@Composable
internal fun rememberMusicApps(): List<AppShortcut> = rememberInstalledApps(MUSIC_APP_PACKAGES)

@Composable
internal fun rememberGoogleMaps(): AppShortcut? = rememberInstalledApps(listOf(GOOGLE_MAPS_PACKAGE)).firstOrNull()
