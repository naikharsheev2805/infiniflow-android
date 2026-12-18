# InfiniFlow: Windows → Android port

This is a native Kotlin port of the Windows Electron app. The text logic and the
Groq calls carry over; the Windows-specific layer is replaced with Android's own mechanisms.

## What maps to what

| Windows (desktop)                          | Android (this port)                                   |
|--------------------------------------------|-------------------------------------------------------|
| Global hold-key hook (hold.ps1)            | Hold-to-talk mic button in the InfiniFlow keyboard (IME)    |
| Paste via SendKeys / clipboard             | `InputConnection.commitText()` into the focused field |
| Command Mode grabs selection (Ctrl+C)      | `getSelectedText()`, and `commitText` replaces it     |
| Enter after paste (K:enter)                | `sendDownUpKeyEvents(KEYCODE_ENTER)`                  |
| Native mic via PowerShell + WAV            | `AudioRecord` at 16 kHz, WAV header in `Recorder.kt`  |
| curl to Groq (Whisper + chat)              | OkHttp, same URLs, models and params (`Groq.kt`)      |
| Text rules in index.html                   | `Pipeline.kt` (fillers, dictionary, snippets, voice commands, modes, tokens) |
| infiniflow-data.json in ~/.infiniflow                  | SharedPreferences + JSON (`Prefs.kt`)                 |
| Settings / History / Style / Dictionary UI | `MainActivity.kt` (native views)                      |
| Tray icon, overlay, globalShortcut         | Not needed: the keyboard is always one tap away       |

## Deliberately dropped

- **Local Whisper command.** It shelled out to a `.exe`. Android can't run that. Porting it
  means bundling whisper.cpp through JNI, which is a separate project.
- **Claude built-in dictation** and `window.claude` bridges. These only worked inside claude.ai.
- **AI clean-up via Claude artifacts API.** Only the Groq path survived. A failed Groq call falls
  back to the local rule-based clean-up, as on desktop.
- **Usage-bar tracking** (the Groq free-tier counter). It is not ported yet. It would be a small
  addition to `Prefs` plus a `Hist`-style list of seconds per call.

## Build

1. Open the `infiniflow-android` folder in Android Studio (Ladybug or newer). It creates the Gradle wrapper.
2. Build → Build APK(s) for a debug APK, or Build → Generate Signed App Bundle/APK for release.
3. Install the APK, open InfiniFlow, tap **Allow microphone**, **Enable InfiniFlow keyboard**, paste your Groq key, and tap **Save**.
4. Switch to any text field and select InfiniFlow Dictation from the keyboard picker. Hold 🎙, speak, release.

Min Android version: 9 (API 28). The switch-keyboard button uses `switchToPreviousInputMethod()`, which needs API 28.

## Things to check when you first run it

- **Microphone from a keyboard.** The IME records through the app's own RECORD_AUDIO grant, so
  grant it in the InfiniFlow app first. On Android 14+ with the keyboard hidden, recording stops
  automatically, as it should.
- **Recording source.** `VOICE_RECOGNITION` avoids some mic processing. If your phone's audio
  sounds quiet or clipped, switch to `MediaRecorder.AudioSource.MIC` in `Recorder.kt`.
- **API key storage.** It is kept in plain SharedPreferences (app-private, not backed up,
  `allowBackup=false`). If you want it encrypted, switch `Prefs` to `EncryptedSharedPreferences`.
- **Language and mode** are read on every dictation, so changes in Settings apply immediately.

## Not verified

This port was written without an Android SDK, so it has not been compiled or run on a device.
Expect a small number of compile fixes on first build (usually imports or Gradle versions).
Test first on a Groq key with a short dictation, then Command Mode, then a long one.
