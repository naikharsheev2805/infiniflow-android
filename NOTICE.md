# Notices and credits

- **sherpa-onnx** (Apache-2.0), k2-fsa. The on-device speech runtime, used as a binary AAR. Fetched by the build with a SHA-256 check.
- **Shruti Android sample** (Apache-2.0), Udgam Labs. `SherpaEngine.kt` and `SpeechSplitter` follow its structure: Moonshine-style pack loading and VAD splitting of long audio. Code adapted, not copied wholesale.
- **Silero VAD** (MIT), snakers4. Voice activity detector, fetched by the build with a SHA-256 check.
- **OkHttp** (Apache-2.0). Network client.
- **OpenWhispr** (Apache-2.0), EdiBianco; **Utterlane** (Apache-2.0), lrq3000. Studied for design ideas only. No code from them is included.
- **VocaPhone** (AGPL-3.0). Studied only. No code from it is included, because AGPL would apply to a distributed app.
- Model packs (e.g. Shruti Hindi) are downloaded separately and keep their own licences. Check the pack's licence before you distribute the APK.

- **FlowDot visuals and behaviour** are ported from the original InfiniFlow overlay (Solar palette, dot/icon/pill/result states, timings, stop icon) in the code you supplied earlier. The code is rewritten for this app.
