# RideLink

A do-it-yourself riding dashboard for bikes: navigation, music, calls and messages, built for gloves
and sunlight. The screen works like Android Auto: a live map with turn-by-turn on 2/3, and the current song
with live notifications on 1/3. Maps, routing and search are free OpenStreetMap services with no API keys. Use one phone, or two phones with one mounted and one in your pocket or with the pillion.

## Quick start
1. Build: `./gradlew :app:assembleDebug`, then install `app/build/outputs/apk/debug/app-debug.apk` on both phones.
2. **One phone:** open RideLink, tap **Single phone** and grant the permissions.
3. **Two phones:**
   - Mounted phone: tap **Mounted screen**.
   - Pocket or pillion phone: tap **Remote / Pillion**.
   - The phones find each other and connect automatically. Keep Bluetooth and Location on for both.
4. On the phone that plays music, allow **Notification access** when asked. RideLink needs it to control
   music and read messages.

## Setup tips
- Pair your **Bluetooth headset and the bike's Bluetooth/app with the pocket phone**, not the mounted one.
- Mounting a phone can damage its camera stabiliser through vibration. Use a damper mount or an old spare phone.

## Docs
- [Architecture](docs/ARCHITECTURE.md)
- [Decisions](docs/DECISIONS.md)
- [Roadmap](docs/ROADMAP.md)
- [Field notes & limitations](docs/FIELD_NOTES.md)

## Branching workflow
1. Do each feature or bug fix on its own branch: `dev/prabhash/<feature-or-bug>`, created from `dev/prabhash/main`.
2. When it's done, merge it into `dev/prabhash/main`.
3. Then merge `dev/prabhash/main` into `main`.

`main` only ever receives code that has already been through `dev/prabhash/main`.
