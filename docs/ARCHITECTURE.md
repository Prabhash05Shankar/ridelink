# RideLink architecture

RideLink is a do-it-yourself "Android Auto for bikes". It turns one or two Android phones into
a riding dashboard: navigation, music, calls and messages, with controls that work with gloves on.

## Modes (roles)

| Role | Device | Owns |
|---|---|---|
| `SOLO` | One phone on the handlebar mount | Everything |
| `DISPLAY` | Mounted phone (an old spare phone without a SIM is fine; needs internet, e.g. the pocket phone's hotspot) | In-app map + turn-by-turn, GPS speed |
| `CONTROLLER` | Pocket phone, or the one handed to the pillion | Audio: music, calls, Bluetooth headset, the bike's own BT app |

**Why audio lives on the controller:** Android normally sends call and music audio to only one
Bluetooth device at a time, and the SIM, headset pairing and the bike maker's app (trip data over BLE)
are all already on the main phone. The mounted phone only needs to draw the map.

## Component map

```
UI (Compose)  ──dispatch(cmd)──►  RideHub  ◄──onPeerMessage──  NearbyLink  ◄──Wi-Fi/BT──► other phone
                 ◄──StateFlows──     │  ports
                                     ├── NavPort    → InAppNavigator  (Photon search → Valhalla motorcycle route → Guidance + VoiceGuide)
                                     ├── MediaPort  → MediaBridge     (MediaSession via NotificationListener)
                                     ├── CallPort   → CallBridge      (TelecomManager / TelephonyCallback)
                                     └── Transport  → NearbyLink      (Nearby Connections P2P_POINT_TO_POINT)
            reporters: TelemetryTracker (GPS speed + battery), RideNotificationListener (messages)
RideService (foreground) creates the bridges for the chosen role and registers them on RideHub.
```

| File | Purpose |
|---|---|
| `core/Protocol.kt` | `Message` types + JSON codec. Unknown types decode to `null`, so a newer peer can't crash an older one. |
| `core/RideHub.kt` | Single source of truth (StateFlows) + **routing**: `handlesLocally(role, cmd)` decides whether to execute here or send to the peer. If the peer is gone, it executes locally as a best effort. |
| `service/RideService.kt` | Foreground service. Wires the ports for each role. |
| `link/NearbyLink.kt` | DISPLAY advertises and CONTROLLER discovers. Auto-reconnects, sends a 5 s heartbeat. |
| `core/Navigation.kt` | Pure navigation model: GeoPoint, Fix, Route, Maneuver, NavProgress, NavState, PlaceSearch. |
| `nav/InAppNavigator.kt` | NavPort. Resolves the destination (coordinates, category or text), routes from the current fix, tracks progress on every fix, reroutes after 3 off-route fixes (at most once per 10 s), and detects arrival. |
| `nav/Guidance.kt` | Pure guidance math: snaps the fix to the route, distance to the next turn, remaining distance and time, off-route check. Also holds `VoicePolicy`. |
| `nav/VoiceGuide.kt` | TTS with navigation-guidance audio attributes and ducking focus, so prompts go to the headset over the music. |
| `nav/osm/*` | `PhotonSearch` (text search, plus category search via `include=osm.amenity.fuel`), `ValhallaRouter` (motorcycle costing), `Polyline` (precision 6), `Http` (identifying User-Agent). |
| `nav/MapsNavigator.kt` | "Open in Google Maps" (two-wheeler intent). Reachable from the trip bar (Maps), each search result, "Search … in Google Maps", the slim bar's map icon and the error card. `NavCommands.openInGoogleMaps` hands over the exact routed destination and stops RideLink's own guidance, so two voices don't overlap. |
| `ui/Immersive.kt` | Full-screen (immersive sticky) mode. It hides the status bar and the navigation bar. MainActivity re-applies it on resume and on focus; `ImmersiveDialog()` does the same in dialog windows. An edge swipe shows the bars briefly, because Android doesn't let an app block that. |
| `ui/shell/RideShell.kt` | Top level for SOLO and DISPLAY. Android Auto-style rail (left in landscape with a clock, bottom in portrait): Home, Navigation, Music, Phone, Messages (unread badge). Starts on **Home**. Auto-switches to Navigation only when a trip starts. A ringing call takes over the screen. Back goes to Home, then to the end-ride confirm. |
| `ui/shell/DashboardScreen.kt` | Launcher grid of big tiles with live subtitles: Navigation (ETA), Music (song), Phone, Messages, Google Maps, installed music apps (real icons), Fuel nearby, Settings, End ride. Also a mini now-playing card. |
| `ui/shell/{Navigation,Music,Phone,Messages,Settings}Screen.kt` | Full screens. Navigation reuses `DriveContent` (map 2/3 + panel 1/3). `AppShortcuts.kt` detects music and maps apps (the package names are in the manifest `<queries>`). |
| `ui/DriveScreen.kt` | Android Auto-style screen for SOLO and DISPLAY. The map takes 2/3 (landscape: right; portrait: top). The panel takes 1/3 with speed, battery, now playing (album art) and live notifications. The map follows the rider and snaps back 10 s after a pan. |
| `ui/map/RideMap.kt` | MapLibre MapView in Compose with the OpenFreeMap dark style. Draws the route (inserted above the roads, below the labels), the rider dot with heading, and the destination. Follow camera. |
| `ui/nav/*` | Turn card, trip bar (ETA, minutes and km left, Maps, End), routing/error/arrived cards, and a Google Maps-style search sheet (slim pill, compact chips, results with distance and a Maps button). Same-named results within 200 m are merged (`dedupe`). |
| `media/MediaBridge.kt` | Controls whatever music app is active. Falls back to media key events. |
| `call/CallBridge.kt` | Call state, answer, reject, end, dial. |
| `notify/RideNotificationListener.kt` | Forwards messenger notifications. Its notification access is also what unlocks MediaSession control. |
| `telemetry/TelemetryTracker.kt` | Battery for every role. GPS speed for SOLO and DISPLAY. |
| `ui/*` | Role select, permissions flow, DriveScreen (SOLO/DISPLAY), RideScreen (CONTROLLER remote: search sheet, mirrored turn card from `NavStatus`). |

## Routing table

| Command | SOLO | DISPLAY | CONTROLLER |
|---|---|---|---|
| Navigate / StopNavigation | local | local | → peer |
| Media / Call / Dial | local | → peer | local |

## Protocol

JSON objects in Nearby `BYTES` payloads. `"t"` holds the type. `PROTOCOL_VERSION` (now 2) is sent in `Hello`.
v2 added `label`/`category` to `nav` and the `nav_status` message (a guidance summary from the navigating phone).
On `Hello`, each side pushes a snapshot of only the state it owns.

## Build

- Toolchain: AGP 8.13.1, Gradle 8.13, Kotlin 2.2.10, JDK 17, compileSdk 36, minSdk 26.
- `./gradlew :app:testDebugUnitTest` runs the JVM tests for the protocol and routing.
- `./gradlew :app:assembleDebug` builds the APK.
