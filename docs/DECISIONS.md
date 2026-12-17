# Decision log

Newest entries go at the top. Each entry has a date, the decision and the reason.


## 2026-12-18: Immersive full-screen mode
**Decision:** hide the status bar and the navigation bar with immersive sticky mode (BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE). Re-apply it on resume, on focus and inside dialogs. Draw into the camera cutout area (SHORT_EDGES).
**Why:** RideLink already shows its own clock and battery, and a bike mount needs every pixel. The system bars only invite accidental taps.
**Not chosen:** app pinning or kiosk mode (lock task). It needs the user to confirm or device-owner setup, and it would block hand-offs to Google Maps and music apps. Android always lets an edge swipe show the bars briefly; they hide again by themselves.

## 2026-12-18: Android Auto-style dashboard as the first screen
- **Why:** The user wants the app to open on a dashboard with multiple options, like Android Auto's home
  screen, instead of going straight to the map.
- **Design:**
  - Single-phone and Mounted modes start on a **launcher grid** with big tiles: Navigation, Music, Phone,
    Messages, Google Maps, installed music apps, Fuel nearby, Settings and End ride. Tiles show live
    subtitles such as ETA, the current song and the latest message.
  - A **persistent rail** (left in landscape, bottom in portrait) switches between Home, Navigation, Music,
    Phone and Messages.
  - Starting a trip auto-switches to Navigation (only on the start transition), as Android Auto does.
    Incoming calls still take over the screen.
  - The navigation view keeps the 2/3 map and 1/3 now playing + notifications split.
- **Out of scope:** the pocket/pillion remote keeps its control screen (RideScreen) for now.

## 2026-12-18: Embedded navigation on a free OSM stack (supersedes "Maps intent" for the main flow)
- **Why:** The user wants an Android Auto-style screen: the map with turn-by-turn on 2/3 of the screen,
  and the current song plus live notifications on 1/3. The Google Maps app can't be embedded in
  another app's layout, so RideLink now draws the map itself.
- **Choice:** The user picked the free OSM stack over the Google Navigation SDK (paid, needs billing and an
  API key) and Mapbox (needs a token, paid beyond the free tier).
  - Map: **MapLibre Android 13.8.0** with the **OpenFreeMap** `dark` style (no key).
  - Routing: **Valhalla** `motorcycle` costing on the public FOSSGIS server (`valhalla1.openstreetmap.de`).
  - Search: **Photon** (`photon.komoot.io`). Quick chips use OSM tag filters such as `amenity:fuel`.
  - Turn-by-turn, off-route detection, rerouting and TTS voice (routed to the headset) are our own code.
    See `nav/Guidance.kt`.
- **Fallback:** "Open in Google Maps" (the old intent) stays available.
- **Trade-offs:**
  - The public servers are fair-use. A large public release needs self-hosting or paid tiers.
  - Address search in India is weaker than Google's.
  - The mounted phone needs internet (for example the pocket phone's hotspot) for map tiles and routing.
- **Protocol v2:** `Navigate` gained `label` and `category`, and the new `NavStatus` message mirrors guidance
  to the remote phone. Older peers ignore unknown fields and types.

## 2026-12-18: Initial architecture
- **Don't use the Android Auto protocol or name.** The head-unit protocol is proprietary and the name
  is Google's trademark. We built our own system that works in a similar way.
- **Navigation is handled by the Google Maps intent** (`google.navigation:q=…&mode=l`), which gives
  two-wheeler routing in India. It's free, needs no API key and the maps are high quality. Trade-offs: we can't
  draw a custom navigation screen, and there's no public API to stop navigation. Possible later options:
  MapLibre with OSM plus OSRM, GraphHopper or Valhalla (free, more work), or the Mapbox/Google Navigation SDK (paid).
- **Phone link uses Nearby Connections (P2P_POINT_TO_POINT).** It works offline, picks Bluetooth or
  Wi-Fi Direct automatically and needs no router or hotspot setup.
- **Audio stays on the CONTROLLER phone.** See ARCHITECTURE.md for the Bluetooth single-sink reason.
- **Protocol is hand-written org.json, not kotlinx.serialization.** It adds no dependency or plugin and
  stays small. Unknown messages are ignored so the protocol can evolve.
- **Auto-accept pairing in the MVP.** TODO: show Nearby's authentication digits and keep a
  "trusted peers" list before a public release.
- **Safety is a product requirement.** In India it's an offence to handle a phone while riding, so the
  rider should never need to touch the screen while moving. Control comes from the pillion, voice or a
  handlebar remote.
