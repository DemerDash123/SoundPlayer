# SoundPlayer 🎵

A fast, beautiful, **100% offline** music player for Android — inspired by Lark Player, but with
**no ads, no tracking, no accounts and no internet permission at all** — and an **AI that runs on your phone**
to sort your music by the language that is sung, its style and mood.

<p>
<img src="docs/screenshots/library.jpg" width="200"> <img src="docs/screenshots/now_playing.jpg" width="200">
<img src="docs/screenshots/lyrics.jpg" width="200"> <img src="docs/screenshots/equalizer.jpg" width="200">
<img src="docs/screenshots/albums.jpg" width="200"> <img src="docs/screenshots/light_theme.jpg" width="200">
</p>

## Why it's better than Lark Player

| | SoundPlayer | Lark Player |
|---|---|---|
| Ads | **None** | Banner, interstitial & video ads |
| Internet permission / trackers | **None** – nothing can leave your phone | Yes |
| AI smart playlists (language / style / mood / "more like these") | ✅ **on the phone, offline** | ❌ |
| App size | ~42 MB (≈36 MB of it are the two AI models) | ~40 MB+ |
| Equalizer | **True 10-band** (Android 9+) + 22 presets, bass boost, 3D surround, volume boost, L/R balance | 10-band |
| Synced lyrics | **Embedded tags (MP3, FLAC, OGG, M4A) + `.lrc`, tap a line to seek**, offline | Online search |
| Gapless playback & smooth fades | ✅ | ❌ |
| Arabic-aware search (أ/ا, ة/ه, harakat) | ✅ | ❌ |

## Features
- **Smart playlists (AI, on-device)**: Playlists → *Smart playlists (AI)* → *Analyze my music*. The phone listens to
  about a minute of every song and groups them by **language that is sung** (Arabic, English, Turkish, Hindi…),
  **style** (Middle Eastern, pop, rap, rock, classical…), **mood** and **sound** (instrumental / vocals / talk).
  **Find similar songs**: pick a few examples (e.g. some Iraqi songs) → ⋮ → *Find similar songs* to rank the whole
  library by how much each song sounds like them (same language preferred). Save any group as a playlist.
  Runs in the background, can be paused, and **nothing is uploaded** – the app still has no internet permission.
- **Library**: Songs, Albums, Artists, Folders, Playlists – sorting, fast scroll, swipe between tabs
- **Playback**: background playback, notification & lock-screen controls, headset/Bluetooth/car buttons,
  gapless, fade in/out, shuffle & repeat, queue with drag-to-reorder, playback speed & pitch, resume where you left off
- **Now Playing**: blurred artwork background with colors taken from the album art, swipe the cover to skip,
  double-tap to like, swipe down to close
- **Lyrics**: synced (karaoke-style) and plain lyrics from tags or `.lrc` files; import or paste your own
- **Equalizer**: 10-band studio EQ with soft limiter, 22 presets (incl. *Arabic / Oud*), bass, 3D, loudness, balance
- **Playlists**: create/rename/delete, Favorites, Recently added/played, Most played, export to M3U
- **Volume buttons**: press Volume Up + Volume Down together to pause/resume (in the app; optionally everywhere
  via an accessibility service that only watches those two keys)
- **Smart shuffle**: shuffle/repeat stay as you left them for every new list, even after closing the app
- **Sorting everywhere**: songs, albums, artists, folders, the playlist list and inside each playlist
- **Multi-select**: long-press to select songs, then add them to any playlist, queue, favorites, share or delete
- **Extras**: sleep timer (incl. "end of song"), home-screen widget, app shortcuts, "Open with" for audio files,
  set as ringtone, share, song info (bitrate, sample rate…), delete, dark/light/system theme with 8 accent colors,
  hides short clips (voice notes, ringtones)
- Android 8.0 → 15+, edge-to-edge UI

## Download
Grab the APK from the [Releases](../../releases) page and install it (allow "Install unknown apps").

## Build
**Android Studio / Gradle:** first run `scripts/get-ai.sh` (downloads whisper.cpp and the two AI models, ~36 MB),
then open the project and run, or `./gradlew assembleDebug`. Without that step the app still builds, just without AI.

**Without the Android SDK** (Debian/Ubuntu tools only):
```bash
sudo apt install aapt dalvik-exchange zipalign apksigner openjdk-17-jdk
ANDROID_JAR=/path/to/android-34.jar ./build.sh
```
(`build.sh` makes a small APK without the AI engine.)

## Tests
- JVM unit tests (queue/shuffle logic, LRC and ID3/FLAC/Ogg/MP4 lyric parsers, EQ math, Arabic search, AI grouping,
  similarity, MFCC/FFT, resampling): `./gradlew test`
- Language-detection self-test on the host with English and Arabic voice fixtures (`ci/ai-fixtures`)
- Every push runs the app on Android 11 and 14 emulators in GitHub Actions (`ci/emulator-test.sh`): it plays music,
  checks media-session state, media keys, lyrics, every screen, runs the AI analysis and checks the English and
Arabic test songs land in the right language groups, and fails on any crash. Screenshots are pushed to the
  `ci-results` branch.

## Tech
Fully translated to Arabic (العربية) with right-to-left layout.

Pure Java on the Android framework: `MediaPlayer` (gapless via `setNextMediaPlayer`), `MediaSession`,
`DynamicsProcessing`/`Equalizer`, `MediaStore`. The AI uses Google's **YAMNet** (TensorFlow Lite, Apache-2.0) for
style/mood/voice, OpenAI's **Whisper tiny** through **whisper.cpp** (MIT, JNI) for language identification on the
parts of a song where someone sings or speaks, and MFCC timbre features for similarity. MIT licensed.
