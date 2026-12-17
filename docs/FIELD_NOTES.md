# Field notes and known limitations

Platform behaviour that matters on real phones and bikes. Add test results below as they come in.

## Known limitations (from the code)
- **Notification access is a manual grant.** Without it there are no message notifications and no
  MediaSession control. Media buttons fall back to sending media keys to the last-used music app.
- **Permissions are checked once per ride.** CallBridge checks READ_PHONE_STATE and MediaBridge checks
  notification access when the ride starts. If either is granted mid-ride, end the ride and start it again.
- **Caller number** is usually null on modern Android because the platform hides it.
- **Reject or end call** doesn't work on Android 8.0–8.1 (API 26–27), which lacks `TelecomManager.endCall`.
- **Stopping navigation** can't end Google Maps guidance because there's no public API. It only brings
  RideLink to the front.
- **Opening Maps from the background** works because RideService is a foreground service. MIUI and ColorOS
  may still block it unless "Display pop-up windows while running in background" is allowed.
- **Battery optimisation** on Samsung, Xiaomi and others can kill the notification listener or GPS.
  Ask users to exempt RideLink. (TODO: prompt for this in the app.)
- **Speed** comes from GPS only. It's blank before the first fix and goes blank after 5 s without one.
- **Nearby permission errors** are detected by the "MISSING_PERMISSION" text in ApiException messages.
  This is a heuristic.
- **Pairing auto-accepts** the first peer. There's no confirmation with auth digits yet.

## Device and bike test log
| Date | Phones | Headset | Bike / BT app | Result |
|---|---|---|---|---|
| 2026-12-18 | vivo I2405, Android 16 (single phone) | none | none | Installs and launches; SOLO permissions flow and foreground service (location + connectedDevice) OK; notification listener binds. Fixed: unstyled text was black on black (no root Surface); landscape media controls were clipped; Prev/Next were lavender. Play with no active media session did nothing (no recent music app). |
| 2026-12-18 | vivo I2405, Android 16 (single phone, 2nd run) | (JBL app installed) | Honda RoadSync installed (com.honda.ms.dm.sab) | MUSIC OK: controlled YT Music (pause x2), now-playing title/artist + play state shown. NAV OK: Fuel chip opened Google Maps turn-by-turn in two-wheeler mode, not blocked by vivo background-launch rules. Call-state listener registered (TelephonyCallback event 6); notification listener bound. NOT YET TESTED: real incoming call answer/reject, WhatsApp message display, RoadSync + headset + RideLink together on a ride. |
| | | | | |
