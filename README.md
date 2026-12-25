# InfiniFlow

**Voice dictation for Android.** Hold the dot, speak, release. The words land in whatever field you are typing in, in any app.

![Latest release](https://img.shields.io/github/v/release/naikharsheev2805/infiniflow-android?label=latest%20release)
![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84)
![Language](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)

---

## Features

- **Dictate anywhere.** A floating dot appears over other apps when you focus a text field. Tap it to speak, tap again to stop.
- **A keyboard too.** InfiniFlow works as an input method, so you can dictate from the keyboard as well.
- **Cloud or on-device.** Cloud dictation uses Groq's Whisper. An offline engine (sherpa-onnx) is in the app as an admin preview.
- **Clean-up that stays faithful.** Rules remove fillers, apply spoken punctuation, handle self-corrections, and match your dictionary. An optional on-device language model can polish the result, and it is accepted only when it keeps your original words.
- **Dictionary, snippets and learned corrections.** Teach it your names and jargon once.
- **Four writing styles.** Pick one by hand, or let InfiniFlow choose from the app you are typing in.
- **Insights.** Words dictated, time saved, streaks, and a shareable card.
- **Private by default.** History is stored only on your phone, and you can switch it off or clear it at any time.
- **Looks you can choose.** Classic and Control Room are available to everyone. Editorial, Holographic and Wood HUD are in admin preview.

## Install

1. Open the [latest release](https://github.com/naikharsheev2805/infiniflow-android/releases/latest) and download `InfiniFlow-<version>.apk`.
2. Open the file on your phone. Android will ask you to allow installs from your browser or files app. Allow it, then install.
3. Open InfiniFlow and sign in, or continue as a guest.
4. Grant microphone access. For the floating dot, also grant display-over-apps and, if you want it to stay out of the way of text fields, the accessibility service.

Updates arrive inside the app. When a new version is out, a pill appears under the page header. Tap it, then **Download and install**. Android asks you to confirm, and a what's-new list appears after the update.

## How it works

```
bubble/FlowDotService    the floating dot and its panel, over other apps
ime/InfiniFlowIme        the keyboard
ui/                      settings, dictionary, snippets, insights, history, update page
Dictation                one dictation: engine, rules, optional polish, history
asr/                     speech engines: cloud (Groq) and on-device (sherpa-onnx, Silero VAD)
text/Cleanup             rule-based clean-up and the polish safety check
data/Db                  local SQLite: dictionary, snippets, learned corrections, history
models/ModelManager      checksummed model downloads
updates/Updates          in-app update checks, download and install
```

## Privacy

- With the cloud engine, your audio is sent to Groq for transcription. If cloud polish is on, the text is sent to Groq too. Turn it off to keep text on the phone.
- Sign-in uses Supabase. The app stores only what it needs to keep you signed in and to show the feature list you have access to.
- Dictation history stays on the phone.
- The accessibility service is used only to insert text into the field you are typing in.

Read the full [privacy policy](privacy.html) and [terms of service](terms.html).

## Release channels

Every build is published to GitHub Releases. Admins see every build. Regular users see a build only after it carries enough public features (three, at the moment). Each release lists what changed.

## Build from source

The GitHub Actions workflow in `.github/workflows/build-apk.yml` builds the APK on each push. It fetches sherpa-onnx and the voice detector with SHA-256 checks, signs with the repository secrets, and publishes the release with `scripts/publish-release.py`.

To build locally you need JDK 17, the Android SDK (compile SDK 35), and the libraries that the workflow downloads into `app/libs` and `app/src/main/assets`.

## Status

- InfiniFlow is distributed as a sideloaded APK. It is not on the Play Store.
- The cloud engine needs a Groq API key, added in Settings.
- The offline engine and the on-device clean-up model are still being measured on real phones.
- Some styles and features are in admin preview and may change.

## License

No license has been chosen yet. Until one is added, all rights are reserved by the author. Third-party notices are in [NOTICE.md](NOTICE.md).
