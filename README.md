# InfiniFlow 2.0.0

Native Android dictation keyboard. Hold the blue button, speak, release. The text goes into the focused field.

## Architecture

```
bubble/FlowDotService    floating dot over other apps: tap to dictate, states copied from the original overlay
ime/InfiniFlowIme        keyboard: record, call Dictation, insert text
ui/MainActivity          settings, dictionary, snippets, offline model, history
Dictation                one dictation: engine -> rules -> optional polish -> history
asr/AsrEngine            interface + AsrRouter (chooses engine, keeps one model loaded)
asr/SherpaEngine         on-device: sherpa-onnx + Silero VAD for long audio
asr/GroqClient           cloud: Groq Whisper, optional polish; retries on busy/network errors
audio/Recorder, Wav      16 kHz mono capture; WAV for the cloud
text/Cleanup             rule-based cleanup, polish safety check, correction pairing
data/Db                  local SQLite: dictionary, snippets, learned corrections, history
models/ModelManager      checksummed pack download (refuses unchecked files)
Settings                 all preferences, with defaults
```

Rules and edits happen in this order: snippets, fillers, spoken punctuation, self-correction,
dictionary aliases, learned corrections, capitalisation and spacing, style.

## Screens and design

Four tabs at the bottom: Settings, Insights, Words, History. Each page has a large title and inset-grouped lists, built from the Apple-style tokens in `ui/Ui.kt`: neutral system greys for light and dark mode, 17pt body text, 44pt rows, concentric 12pt corners, and a single accent colour you choose in Settings. Android uses Roboto rather than SF Pro, which the design system cannot change.

## Insights

Opened from the top of the main screen. Covers dictations made with Keep history on:
- Words dictated, words per minute, time saved (against typing at 45 wpm), fixes made by cleanup
- Current and longest streak, and a 12-week activity grid
- Where the words went, by writing style, and by engine (cloud or on this phone)
- A Share tab that makes a 1080 x 1350 image and opens the system share sheet

Dictations made before version 2.1.3 have no word count or duration, so they are not in the numbers.

## Permissions, and who grants each one

| Permission | Type | Who turns it on | Used for |
|---|---|---|---|
| Microphone | Dialog | Pressed in the app, system asks Allow/Deny | Recording |
| Notifications | Dialog (Android 13+) | Pressed in the app | Required notice while FlowDot is running |
| Display over other apps | Switch in system settings | User, via the Display over other apps screen | FlowDot bubble |
| Accessibility | Switch in system settings | User, after "Allow restricted settings" on Android 13+ | Typing into other apps, and detecting text fields so FlowDot appears only there |

Without Accessibility, FlowDot stays visible everywhere, and text goes to the clipboard to paste.

## What works in this build

- Cloud dictation through Groq Whisper, with retries.
- Rule-based cleanup, tested against 14 sample dictations (all pass).
- Dictionary with aliases, snippets, learned corrections from the History screen.
- Four writing styles, and an automatic choice from the app you type in.
- Optional cloud polish, accepted only when it keeps the original words.
- Local history that can be switched off or cleared.
- Offline engine code path: loads a pack, splits long audio with VAD. **Not run on a phone yet.**

## What you must do before offline works

1. Fill in the download links and SHA-256 checksums for the pack in `app/src/main/assets/models/manifest.json`.
   A blank link or checksum is refused on purpose. Pick model files from a page you trust.
2. In the app: Settings > Offline model > Download. Then set the engine to offline.
3. Test on a short Hindi sentence, a Hinglish sentence, and a 60-second recording.

## What is not verified

- **Never compiled for Android.** Cleanup logic was compiled and tested here. The Android code
  was checked for syntax, but could not be built without the Android SDK and library jars. The GitHub build is the first real compile.
- **Offline accuracy and speed on a phone are unmeasured.** Shruti's own docs say some language builds failed its tests; Hindi was one of those in the ONNX form. Measure before you trust it.
- Recording from the keyboard only works while the InfiniFlow app has microphone permission.
- Streaming partial text, undo of the last insertion, and per-app custom modes are not built.

## Build

Pushed to GitHub, the workflow fetches sherpa-onnx and Silero (checksummed), signs with your secrets, and produces `infiniflow-apk`.
