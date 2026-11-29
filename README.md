# ScheduleZero Client

The ScheduleZero apps. Both talk to the sync server in
[ScheduleZeroServer](https://github.com/KayonAIOSS/ScheduleZeroServer) (protocol: its `server/PROTOCOL.md`).

| Folder | What |
|---|---|
| `android/` | Android app (Kotlin, Jetpack Compose). Build: `cd android && ./gradlew assembleDebug`. |
| `web/` | Web app (Rust compiled to WebAssembly), iPhone-first, plus a desktop layout. Served by the server's Docker image. Build: `cd web && trunk build --release --public-url /ScheduleZero/`. |
| `ci/` | End-to-end test that drives the web app against the real server, and the theme generator. |

Both apps get the same features. When one changes, the other should follow where it makes sense.

CI builds the web app and runs the end-to-end test against the server repo, and builds the Android
APK (download it from the run's artifacts, or from a Release for `v*` tags). The server repo
rebuilds its Docker image within 30 minutes of a change here.
