# Tunelyx

A native Android music discovery app built with Jetpack Compose and Media3. Tunelyx streams 30-second previews across multiple audio providers, builds a personal taste profile, and filters out the noise.

---

## Preview

<p align="center">
  <img src="docs/screenshots/discover-dark.jpg" width="31%" alt="Discover Deck - Dark Mode" />
  <img src="docs/screenshots/discover-light.jpg" width="31%" alt="Discover Deck - Light Mode" />
  <img src="docs/screenshots/library.jpg" width="31%" alt="Library & Playback" />
</p>

<p align="center">
  <em>Discover Deck (Pure AMOLED Dark) &nbsp;&bull;&nbsp; Discover Deck (Light Theme) &nbsp;&bull;&nbsp; Library &amp; Background Mini-Player</em>
</p>

---

## Features

- **Multi-Service Engine** — Resolves and streams previews across JioSaavn, YouTube Music, and iTunes/Apple Music with automatic connectivity-aware recovery.
- **Track Search & Radio** — Search tracks directly inside Discover with cross-provider matching, instant preview playback, and artist radio seeding.
- **Taste Analytics** — Dynamic cubic bezier curves visualize your genre and artist affinities over active listening sessions.
- **Audio Hygiene** — Word-boundary filters suppress slowed+reverb, nightcore, sped-up, live cuts, acoustic tracks, and remixes.
- **Custom Blacklist** — Case-insensitive keyword blacklist and blocked artist management.
- **AMOLED UI** — True `#000000` dark and light themes, adaptive immersive dock, and customizable accent colors.
- **Library Portability** — Streaming v2 JSON backup export/import, plain-text (`Song - Artist`) import with lazy preview resolution, and GitHub release update checks.

---

## Build

### Prerequisites
- Android Studio Ladybug or newer
- JDK 17 or 21 (`JAVA_HOME`)
- Android SDK Platform 33+

### Commands

```bash
# Clone
git clone https://github.com/new-chandu/tunelyx.git
cd tunelyx

# Run unit tests & compile Android instrumented tests
./gradlew testDebugUnitTest compileDebugAndroidTestKotlin

# Build release APK
./gradlew assembleRelease
```

---

## Architecture

- **UI:** Jetpack Compose, Material 3, Coil
- **Audio:** AndroidX Media3 (ExoPlayer) with LRU offline preview cache
- **State:** MVI / MVVM with Coroutines & StateFlow
- **Storage:** SQLite (`TunelyxDbHelper`) + SharedPreferences
