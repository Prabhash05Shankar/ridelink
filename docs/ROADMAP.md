# Roadmap

## Phase 1: MVP (in progress)
- [x] Gradle project, protocol, RideHub routing, and unit tests
- [x] Single-phone (SOLO) mode: navigation intent, media, calls, messages, speed
- [x] Two-phone link (Nearby) with DISPLAY and CONTROLLER roles
- [ ] Test on real devices: two phones, a BT headset, and a bike with its own BT app at the same time
- [ ] Record per-brand Bluetooth findings (TVS, RE, Bajaj, Hero, Honda, Yamaha) in `docs/FIELD_NOTES.md`

## Phase 2: Hands-free control
- [ ] Handlebar BLE remote (cheap media remotes send key events; also an ESP32 remote) mapped to RideHub.dispatch
- [ ] Voice commands (SpeechRecognizer): "navigate home", "next song", "call <fav>"
- [ ] Read messages aloud (TextToSpeech) and auto-reply "I'm riding"
- [ ] Lock touch above a set speed on the mounted phone

## Phase 3: Safety
- [ ] Crash detection (accelerometer spike, then stillness, then a countdown, then an SOS SMS with location)
- [ ] Live location sharing with family during a ride
- [ ] Speed limit warnings and rain alerts on the route

## Phase 4: Social and extras
- [ ] Rider–pillion intercom over the phone link
- [ ] Group ride mode (several bikes on one map, regroup point, "rider fell behind" alerts)
- [ ] Trip log (route, top and average speed, lean angle)
- [ ] Service, PUC and insurance reminders
- [ ] Offline maps and our own navigation screen (MapLibre and OSM)
- [ ] Kiosk/launcher mode for the mounted phone, and heat/thermal protection
- [ ] Pairing confirmation with auth digits and a trusted-peers list
