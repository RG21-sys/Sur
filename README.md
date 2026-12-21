# Sur – Offline Music Player (v0.3.0)

Sur is an Android offline music player for user-selected local audio files.

## Technology
- Kotlin, Jetpack Compose, Material 3
- AndroidX Media3 ExoPlayer + MediaSessionService for background playback
- Room database for persistent imported library and lyric text
- Storage Access Framework for manual audio and `.lrc` import

## v0.3 additions
- Room-backed music library; imported track metadata and persisted document URIs survive app restarts.
- Embedded MP3 ID3v2 `USLT` unsynchronised lyrics extraction (where present).
- Manual `.lrc` import associated with the currently playing track.
- Spotify-inspired lyrics view with active-line highlighting, auto-scroll, and tap-to-seek for timestamped LRC files.
- Untimed embedded lyrics are displayed as text but cannot be karaoke-synchronised because the source contains no timestamps.

## Build
Open this folder in Android Studio (a recent version with Kotlin 2.0.21 / AGP 8.7.3 support), allow Gradle sync, then Build > Build Bundle(s) / APK(s) > Build APK(s).

Target SDK 35, minimum SDK 26. Android 14 (API 34) is supported. On Android 13+, Sur requests notification permission so media notifications can be shown. Background playback uses a media-playback foreground service and MediaSession.

## Important limitations / testing
- This source update has not been compiled or tested on physical devices in this environment.
- Device vendors may apply battery restrictions; allow Sur background activity / unrestricted battery use if playback is stopped by aggressive battery management.
- Embedded lyric extraction currently targets ID3v2 USLT frames in MP3 files. Other embedded lyric formats are not yet supported.
- The app stores selected document URI permissions. If a user deletes/moves the source file or revokes access, the track may become unavailable; re-import it.
- Synchronized line timing requires timestamped `.lrc` lyrics. Plain embedded lyrics are displayed without timed highlighting.
