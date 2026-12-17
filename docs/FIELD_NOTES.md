# Field notes and known limitations

Platform behaviour that matters on real phones and bikes. Add test results below as they come in.

## Known limitations (from the code)
- **Notification access is a manual grant.** Without it there are no message notifications and no
  MediaSession control. Media buttons fall back to sending media keys to the last-used music app.
- **Permissions are checked once per ride.** CallBridge checks READ_PHONE_STATE and MediaBridge checks
  notification access when the ride starts. If either is granted mid-ride, end the ride and start it again.
- **Caller number** is usually null on modern Android because the platform hides it.
- **Reject or end call** doesn't work on Android 8.0–8.1 (API 26–27), which lacks `TelecomManager.endCall`.
- **"Open in Google Maps" fallback:** stopping can't end Google Maps guidance because there's no public API. It only brings
  RideLink to the front.
- **Opening Maps from the background** works because RideService is a foreground service. MIUI and ColorOS
  may still block it unless "Display pop-up windows while running in background" is allowed.
- **Battery optimisation** on Samsung, Xiaomi and others can kill the notification listener or GPS.
  Ask users to exempt RideLink. (TODO: prompt for this in the app.)
- **Speed** comes from GPS only. It's blank before the first fix and goes blank after 5 s without one.
- **Nearby permission errors** are detected by the "MISSING_PERMISSION" text in ApiException messages.
  This is a heuristic.
- **Pairing auto-accepts** the first peer. There's no confirmation with auth digits yet.

- **In-app navigation needs internet** for map tiles, search and routing, on the phone that
  navigates. A spare mounted phone without a SIM needs the pocket phone's hotspot.
- **Public OSM servers** (Photon, Valhalla FOSSGIS, OpenFreeMap) are fair-use with no SLA.
- **Map layering:** the OpenFreeMap style has symbol layers before its road layers. The route must be
  inserted after the last line layer, or the roads cover it.

## Device and bike test log
| Date | Phones | Headset | Bike / BT app | Result |
|---|---|---|---|---|
| 2026-12-18 | vivo I2405, Android 16 (single phone) | none | none | Installs and launches; SOLO permissions flow and foreground service (location + connectedDevice) OK; notification listener binds. Fixed: unstyled text was black on black (no root Surface); landscape media controls were clipped; Prev/Next were lavender. Play with no active media session did nothing (no recent music app). |
| 2026-12-18 | vivo I2405, Android 16 (single phone, 2nd run) | (JBL app installed) | Honda RoadSync installed (com.honda.ms.dm.sab) | MUSIC OK: controlled YT Music (pause x2), now-playing title/artist + play state shown. NAV OK: Fuel chip opened Google Maps turn-by-turn in two-wheeler mode, not blocked by vivo background-launch rules. Call-state listener registered (TelephonyCallback event 6); notification listener bound. NOT YET TESTED: real incoming call answer/reject, WhatsApp message display, RoadSync + headset + RideLink together on a ride. |
| 2026-12-18 | vivo I2405, Android 16 (SOLO, embedded nav) | n/a | n/a | DriveScreen works in portrait (map top 2/3) and landscape (panel left 1/3). Live map in Jaipur. Fuel chip → nearest pump via Photon → Valhalla motorcycle route (3.2 km, 10 min), turn card and trip bar OK. Album art, title, artist and play state shown. Fixed: route hidden under roads (layer order). Added auto re-centre after 10 s. Not tested yet: moving ride, rerouting, voice prompts. |
| 2026-12-18 | vivo I2405, Android 16 (SOLO) | n/a | n/a | Slim Google Maps-style "Search here" bar and slim search sheet OK. "railway station" showed 3 identical rows (OSM node, way and relation), fixed with dedupe. Maps button on a result and on the trip bar opens Google Maps two-wheeler nav, and RideLink guidance stops (back to Idle). Attribution moved bottom-left (it was under the search bar). |
| 2026-12-18 | vivo I2405, Android 16 (SOLO, dashboard) | n/a | n/a | Dashboard opens first in portrait (2 columns plus a bottom bar) and landscape (rail with clock plus a 5x2 grid). Real icons for YouTube Music and Wynk detected. Rail switches Home, Navigation, Music, Phone and Messages. The Fuel tile routes and auto-switches to Navigation. Fixed: tile subtitles clipped (tile 132 dp to 150 dp). "Nothing playing" was correct (the YT Music session had ended). |
| 2026-12-18 | vivo I2405, Android 16 (SOLO, full screen) | n/a | n/a | Immersive mode: status bar and gesture bar hidden (dumpsys: statusBars and navigationBars visible=false). Music screen runs edge to edge. The strip at the top in portrait is the camera cutout area, kept clear on purpose. |
| | | | | |
