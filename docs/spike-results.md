# Spike Results & Technical Choices

**Project:** Music Player (Android)
**Related Design Doc:** [android-music-player-design.md](android-music-player-design.md)
**Last Updated:** 2026-12-07

---

## Spike S1: Tags and Safe Write

**Status:** Completed (MP3 and M4A verified on Android 14)
**Decision:** **TagLib (`io.github.kyant0:taglib:1.0.6`)** selected as the primary tag library behind the `TagService` interface.

### Candidates Evaluated
1. **TagLib (`io.github.kyant0:taglib:1.0.6`)** — C++ TagLib via Android JNI (`ParcelFileDescriptor` API: `TagLib.getMetadata`, `TagLib.savePropertyMap`).
2. **JAudioTagger (`net.jthink:jaudiotagger:3.0.1`)** — Pure JVM library (`AudioFileIO`, `MP3File`, `ID3v24Tag`).

### Test Environment & Fixtures
- **Fixtures:** Copies of 15 real `.mp3` files and 1 `.m4a` file (`Medley-Maximum Melodies.m4a`) from `app/src/test/java/com/veritas/musicplayer/testAudios/`.
- **JVM test:** `SpikeS1JAudioTaggerTest.spikeS1_jaudiotagger_realMp3Copies` (`app/src/test/java/com/veritas/musicplayer/SpikeS1JAudioTaggerTest.kt`).
- **Android 14 instrumented test:** `SpikeS1AndroidTest.spikeS1_tagLibAndRenameOnAndroid14SharedStorage` (`app/src/androidTest/java/com/veritas/musicplayer/SpikeS1AndroidTest.kt`) run on `emulator-5554` (Android 14 / API 34) with `MANAGE_EXTERNAL_STORAGE` granted.

### Observed Results

| Check | TagLib (`1.0.6`, Android 14) | JAudioTagger (`3.0.1`, JVM & Android 14) |
|---|---|---|
| **Test outcome** | Passed (1/1 on 3 MP3 copies) | Passed (1/1 on 15 MP3 copies on JVM; 1 MP3 copy on Android 14 ART) |
| **Audio-portion SHA-256 preserved** | Yes (`hashMatch=true` on all 3 tested files) | Yes (`audioHashMatch=true` on all 15 JVM files & 1 Android file) |
| **Custom fields (`SONG_ID`, ReplayGain)** | Read/wrote `SONG_ID`, `REPLAYGAIN_TRACK_GAIN`, `COMMENT` via `propertyMap`; preserved existing `TXXX`/URL properties | Read/wrote `TXXX:SONG_ID`, `TXXX:replaygain_track_gain`, `COMMENT`; preserved existing `TXXX` frames |
| **Embedded cover art** | Preserved (`pics=1->1` on `Money Lover-Sauti Sol.mp3`) | Preserved (`art=1->1` on all files with artwork) |
| **ID3v2 version** | — | All 15 MP3s were `ID3v24Tag` before and remained `ID3v24Tag` after writing via `iD3v2TagAsv24` |
| **Android 14 ART compatibility** | Native `.so` + `ParcelFileDescriptor` worked cleanly | Worked without missing-JDK-class errors on tested MP3s |

### Key Findings & Gotchas
1. **Android 14 shared-storage rename semantics:**
   With `MANAGE_EXTERNAL_STORAGE` granted on Android 14 (API 34), both `File.renameTo(target)` and `Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)` succeeded when replacing existing files in `/sdcard/Music/SpikeS1/`. No fallback write-back strategy is needed for standard shared storage.
2. **C6 `MediaExtractor` duration tolerance:**
   `MediaExtractor` parsed every modified temp file, but its reported `MediaFormat.KEY_DURATION` shifted slightly when the ID3v2 tag size changed (`8 ms` on `AI K-Pop-AI.mp3`, `16 ms` on `Iran Diss-Unknown.mp3`, `0 ms` on `Money Lover-Sauti Sol.mp3`). The C6 playability verification step must allow a small duration tolerance (e.g., `< 1 s`) rather than requiring exact microsecond equality.
3. **Existing tags in real files:**
   None of the 15 sample MP3s currently contain `SONG_ID` or `replaygain_track_gain` tags; two files (`AI K-Pop-AI.mp3`, `Tauba-Zack Knight_Priyanshi Srivastava.mp3`) contained encoder/brand `TXXX` frames, all of which survived writes.
4. **Temp-file naming (if using JAudioTagger):**
   `AudioFileIO.read(file)` infers format from the file extension and throws `CannotReadException` on `.tmp` files; `AudioFileIO.readAs(file, ext)` or keeping the audio extension on temp files avoids this.

### Choice & Rationale
- **Selected:** **TagLib (`io.github.kyant0:taglib:1.0.6`)**.
  - Native C++ TagLib is well-suited for multi-format metadata (MP3, M4A/MP4, FLAC, OGG, Opus, WAV) through a single `propertyMap` + `pictures` API and integrates directly with Android `ParcelFileDescriptor`s.
  - `TagService` will wrap TagLib so the implementation remains swappable if needed (JAudioTagger `3.0.1` remains a viable pure-JVM fallback).

- **M4A verification (`Medley-Maximum Melodies.m4a` on Android 14):**
  - `SpikeS1AndroidTest.spikeS1_tagLibM4aOnAndroid14` passed (`1/1`).
  - Existing keys read: `[ARTIST, GENRE, TITLE, #$COVER_URI, #$REFERRER_URL]`.
  - Writing `SONG_ID`, `REPLAYGAIN_TRACK_GAIN`, `COMMENT`, and multi-value `ARTIST = [Artist One, Artist Two]` via temp-copy + `File.renameTo` succeeded; all fields and multi-value `ARTIST` survived (`artistsRead=[Artist One, Artist Two]`), artwork preserved (`pics=1->1`), `MediaExtractor` duration delta was `0 ms`, and `mdat` audio-payload SHA-256 matched byte-for-byte (`mdatHashMatch=true`).

- **`BasicFileAttributes.creationTime()` on Android 14 shared storage (Visual Design Section 9 & 10.1):**
  - `SpikeS1AndroidTest.spikeS1_basicFileAttributesCreationTimeOnSharedStorage` passed (`1/1`) on `emulator-5554` (API 34).
  - When a freshly created file in `/sdcard/Music/SpikeS1/creation_time_work/` had `lastModified` backdated by 10 days, `Files.readAttributes(..., BasicFileAttributes::class.java).creationTime()` returned the exact `lastModifiedTime()` (`createdBeforeMs=1795849461000`, `modifiedBeforeMs=1795849461000`, `eqBefore=true`).
  - After a rename-over write (`temp.renameTo(target)`), `creationTime()` updated to the new `lastModifiedTime()` (`createdAfterMs=1796713463000`, `modifiedAfterMs=1796713463000`, `eqAfter=true`).
  - **Conclusion:** Android 14 shared storage does not expose an independent filesystem creation time; `creationTime()` mirrors `lastModifiedTime()`. Per Visual Design Section 10.1, `song.date_added` (Date Created) must be set once at first sight (using first-seen time or initial `file_modified` fallback) and never overwritten on later scans or tag edits.

---

## Spike S2: EQ (Media3 AudioProcessor)

**Status:** Completed (Passed on JVM and Android 14 emulator)
**Decision:** Proceed with custom 10-band float biquad `BaseAudioProcessor` (`SpikeS2EqualizerAudioProcessor`) in Media3 (`androidx.media3:media3-exoplayer:1.11.1`), with preamp and brickwall peak limiter.

### Implementation & Test Coverage
- **Processor:** `SpikeS2EqualizerAudioProcessor` (`app/src/main/java/com/veritas/musicplayer/sound/SpikeS2EqualizerAudioProcessor.kt`)
  - 10 peaking EQ biquad bands (`31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000` Hz; `Q ≈ 1.414`, `±12 dB` per band) + `±12 dB` preamp + brickwall peak limiter (`threshold = 0.98f`, instant attack, ~50 ms release).
  - Supports both `C.ENCODING_PCM_FLOAT` and `C.ENCODING_PCM_16BIT` in float DSP, with ~15 ms parameter slewing (coefficients updated every 32 frames during ramps).
- **JVM test:** `SpikeS2EqualizerTest` (`app/src/test/java/com/veritas/musicplayer/SpikeS2EqualizerTest.kt`) — **4/4 passed**.
- **Android 14 instrumented test:** `SpikeS2Media3AndroidTest` (`app/src/androidTest/java/com/veritas/musicplayer/SpikeS2Media3AndroidTest.kt`) on `emulator-5554` (API 34) — **1/1 passed**.

### Observed Results
- **Sine-sweep accuracy (+6 dB target per band, 48 kHz stereo float):**
  - `31 Hz`: `+6.09 dB`
  - `62 Hz`: `+6.00 dB`
  - `125 Hz`: `+5.98 dB`
  - `250 Hz` – `16000 Hz`: `+6.00 dB`
- **No-click gain-change check:** Abrupt `0 dB -> +12 dB -> -12 dB -> 0 dB` jumps on a `1000 Hz` sine wave (`0.2` amplitude) produced a maximum sample-to-sample delta of `0.1039` (matching the continuous sine slope, with no step discontinuity).
- **Limiter check:** With `+12 dB` preamp and `+12 dB` on `1000 Hz` (`0.5` amplitude input), an initial 0.5 ms attack ramp allowed a `2.4031` first-sample overshoot; switching to **instant attack** (`desiredGain < limiterGain`) + 50 ms smooth release capped the output peak at **`0.9800`**.
- **CPU usage (60s @ 48 kHz stereo float, all 10 bands active):**
  - **JVM:** `394.64 ms` (`0.658%` of 1 core).
  - **Android 14 emulator (debug build):** `4836.36 ms` (`8.061%` of 1 core).
- **Media3 ExoPlayer pipeline:** `DefaultRenderersFactory.buildAudioSink` with `DefaultAudioSink.Builder(context).setEnableFloatOutput(true).setAudioProcessors(arrayOf(eqProcessor))` played a 2-second 44.1 kHz stereo WAV to `Player.STATE_ENDED` while toggling band gains (`0 -> +12 -> -12 dB`) mid-playback with no errors.

## Spike S3: Playback Shell

**Status:** Completed (MP3 and M4A/AAC verified on Android 14)
**Decision:** Proceed with Media3 `MediaSessionService` (`androidx.media3:media3-session:1.11.1`), `ExoPlayer` with `handleAudioFocus = false`, a custom `AudioFocusManager`, and `MediaButtonReceiver` + `MediaSession.Callback.onPlaybackResumption`.

### Implementation & Test Coverage
- **Service & manifest:** `SpikeS3PlaybackService` (`app/src/main/java/com/veritas/musicplayer/playback/SpikeS3PlaybackService.kt`) and `androidx.media3.session.MediaButtonReceiver` registered in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) with `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, and `WAKE_LOCK`.
- **Instrumented test:** `SpikeS3PlaybackTest.spikeS3_ignorePermanentFocusLoss_andGaplessMp3Transition` (`app/src/androidTest/java/com/veritas/musicplayer/SpikeS3PlaybackTest.kt`) on `emulator-5554` (Android 14 / API 34) — **1/1 passed**.
- **Force-stop media-button test:** `adb shell am force-stop com.veritas.musicplayer` followed by `adb shell cmd media_session dispatch play-pause` on `emulator-5554`.

### Observed Results
1. **Disabling Media3 built-in audio focus (item 7):**
   - `ExoPlayer.Builder(context).setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)` cleanly disables ExoPlayer's built-in focus handling so our custom `AudioManager.OnAudioFocusChangeListener` has full control.
2. **Permanent focus loss set to Ignore on Android 14 (item 9):**
   - When a competing `AudioFocusRequest` (`AUDIOFOCUS_GAIN`) triggered `onAudioFocusChange(-1)` (`AUDIOFOCUS_LOSS`), `SpikeS3PlaybackService` ignored the loss and `ExoPlayer` kept playing (`stillPlaying=true` after 1 second); Android 14 did not mute or stop playback.
3. **Headset media-button resume when app is closed (item 8):**
   - After `am force-stop com.veritas.musicplayer`, dispatching `play-pause` (`KEYCODE_MEDIA_PLAY_PAUSE`, `keyCode=85`) woke `SpikeS3PlaybackService` (`onStartCommand: action=android.intent.action.MEDIA_BUTTON`), invoked `onMediaButtonEvent`, triggered `MediaSession.Callback.onPlaybackResumption(isForPlayback=true)`, restored the saved MP3, requested music audio focus (`result=1`), and started playing (`onIsPlayingChanged: true`).
4. **Gapless playback on MP3 and M4A/AAC (item 13):**
   - Queuing two real MP3s (`Iran Diss-Unknown.mp3` -> `Shule Naipenda-Unknown.mp3`) transitioned automatically via `onMediaItemTransition(..., MEDIA_ITEM_TRANSITION_REASON_AUTO)` (`reason=1`) with no playback errors.
   - `SpikeS3PlaybackTest.spikeS3_gaplessM4aAacTransition` passed (`1/1`) on `Medley-Maximum Melodies.m4a`, transitioning automatically via `MEDIA_ITEM_TRANSITION_REASON_AUTO` with no errors.

## Spike S4: Crossfade
*Pending (scheduled after M6).*
