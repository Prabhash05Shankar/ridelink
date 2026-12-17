# RideLink architecture

RideLink is a do-it-yourself "Android Auto for bikes". It turns one or two Android phones into
a riding dashboard: navigation, music, calls and messages, with controls that work with gloves on.

## Modes (roles)

| Role | Device | Owns |
|---|---|---|
| `SOLO` | One phone on the handlebar mount | Everything |
| `DISPLAY` | Mounted phone (an old spare phone without a SIM is fine) | Navigation (Google Maps), GPS speed |
| `CONTROLLER` | Pocket phone, or the one handed to the pillion | Audio: music, calls, Bluetooth headset, the bike's own BT app |

**Why audio lives on the controller:** Android normally sends call and music audio to only one
Bluetooth device at a time, and the SIM, headset pairing and the bike maker's app (trip data over BLE)
are all already on the main phone. The mounted phone only needs to draw the map.

## Component map

```
UI (Compose)  ──dispatch(cmd)──►  RideHub  ◄──onPeerMessage──  NearbyLink  ◄──Wi-Fi/BT──► other phone
                 ◄──StateFlows──     │  ports
                                     ├── NavPort    → MapsNavigator   (google.navigation:…&mode=l)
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
| `nav/MapsNavigator.kt` | Opens Google Maps two-wheeler navigation through an intent. Free, no API key. |
| `media/MediaBridge.kt` | Controls whatever music app is active. Falls back to media key events. |
| `call/CallBridge.kt` | Call state, answer, reject, end, dial. |
| `notify/RideNotificationListener.kt` | Forwards messenger notifications. Its notification access is also what unlocks MediaSession control. |
| `telemetry/TelemetryTracker.kt` | Battery for every role. GPS speed for SOLO and DISPLAY. |
| `ui/*` | Role select, permissions flow, RideScreen (SOLO/CONTROLLER), DisplayScreen. |

## Routing table

| Command | SOLO | DISPLAY | CONTROLLER |
|---|---|---|---|
| Navigate / StopNavigation | local | local | → peer |
| Media / Call / Dial | local | → peer | local |

## Protocol

JSON objects in Nearby `BYTES` payloads. `"t"` holds the type. `PROTOCOL_VERSION` is sent in `Hello`.
On `Hello`, each side pushes a snapshot of only the state it owns.

## Build

- Toolchain: AGP 8.13.1, Gradle 8.13, Kotlin 2.2.10, JDK 17, compileSdk 36, minSdk 26.
- `./gradlew :app:testDebugUnitTest` runs the JVM tests for the protocol and routing.
- `./gradlew :app:assembleDebug` builds the APK.
