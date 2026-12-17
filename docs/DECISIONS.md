# Decision log

Newest entries go at the top. Each entry has a date, the decision and the reason.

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
