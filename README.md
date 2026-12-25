# NoorVoice TTS

An offline Android text-to-speech engine for **Bengali, Arabic and English**, built with
[Sherpa-ONNX](https://github.com/k2-fsa/sherpa-onnx) v2.0.4.

NoorVoice registers itself as a normal Android TTS engine. After you set it as the
preferred engine, TalkBack, notification readers and e-book apps speak through it.

- App name: **NoorVoice TTS** (`app/src/main/res/values/strings.xml`, one line to edit)
- Application ID: `com.noorvoice.tts`
- Minimum Android: 7.0 (API 24), target SDK 35

## Features

- **System TTS engine** (`TrilingualTtsService`) with `TTS_SERVICE`,
  `CHECK_TTS_DATA`, `GET_SAMPLE_TEXT` and `CONFIGURE_ENGINE` support.
  It reports `bn-BD`, `bn-IN`, `ar-SA`, `ar`, `en-US`, `en-GB`.
- **Warm Sherpa-ONNX engine**: one `OfflineTts` instance stays in memory. An
  optional foreground service keeps it warm between requests.
- **Clause streaming**: long text is split at `, । . ? ! ، ؟` and synthesised with
  a lookahead queue straight into `SynthesisCallback.audioAvailable()`. The first
  sound starts as soon as the first clause is ready.
- **Text repair** (`TrilingualTextRepair`): zero-width junk, Arabic Tatweel,
  decomposed Bengali letters, broken PDF matra order, NFC, duplicate matras and
  harakat, and spoken numbers / decimals / percent in all three languages.
- **Unified IPA G2P** (`TrilingualG2P`): inline script segmentation, rule based
  Bengali and Arabic, English lexicon plus rules, and a permanent custom
  pronunciation dictionary.
- **Voice import**: pick `model.onnx` + `tokens.txt` (or a `.zip`) in the app. The
  model is copied to internal storage and survives restarts. A model bundled in
  `app/src/main/assets/tts-model/` also works.
- **Material 3 UI** with model status, test box, import, dictionary, battery
  shortcut and a button that opens Android's text-to-speech settings.

## Get a voice model

Download any **non-streaming (offline) VITS** Sherpa-ONNX model, for example:

- English: `vits-piper-en_US-amy-low` (22.05 kHz)
- Bengali / Arabic: any Sherpa-ONNX VITS model for that language

Each package contains `model.onnx` and `tokens.txt` (sometimes `lexicon.txt`).
Put them into a `.zip` and use **Import Voice Model** in the app, or extract them
into `app/src/main/assets/tts-model/` before building.

NoorVoice feeds IPA to the model through `GenerationConfig.phonemeCodepoints`
when `tokens.txt` contains every IPA symbol. Otherwise it falls back to normal
text input, so lexicon based VITS models keep working.

## Build

```bash
# 1. fetch the Sherpa-ONNX v2.0.4 native libs and Kotlin API (same as CI)
bash tools/fetch-sherpa.sh

# 2. build
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

### GitHub Actions

`.github/workflows/build-apk.yml` runs on every push and pull request:

1. takes the picture from the repository root and applies it to every launcher
   icon and the in-app logo (if a picture is present),
2. downloads the Sherpa-ONNX `v2.0.4` Android `.so` files for `arm64-v8a` and
   `armeabi-v7a` into `app/src/main/jniLibs/`,
3. downloads the matching Kotlin API from the `v2.0.4` tag,
4. runs the unit tests,
5. builds `assembleDebug` and uploads the APK as an artifact.

## Custom logo

Upload your own picture to the repository root: name it **`logo.png`**, or upload
any `.png`, `.jpg`, `.jpeg` or `.webp` file. The workflow resizes it into
`mipmap-mdpi` … `mipmap-xxxhdpi` (`ic_launcher.png` and `ic_launcher_round.png`),
`drawable/ic_launcher_foreground.png` and `drawable/app_logo.png` before the APK
is compiled. No code change is needed. A tall portrait picture is cropped from the
top, so the face stays inside the icon. If no picture is in the root, the default
icons stay.

## Set as the default engine

1. Open the app and tap **Set as Default System TTS**.
2. In Android settings choose **NoorVoice TTS** as the preferred engine.
3. Tap **Text-to-speech output → Settings** to check the voice data.

## Tests

```bash
./gradlew testDebugUnitTest
```

`TrilingualTextRepairTest` covers broken PDF matras, duplicate matras and
harakat, NFC, and number expansion. `TrilingualG2PTest` covers mixed
Bengali/Arabic/English segmentation, conjuncts, Arabic sun letters and shaddah,
the English lexicon and custom dictionary overrides.

## Project layout

```
app/src/main/java/com/noorvoice/tts/
  MainActivity.kt              Material 3 home screen
  engine/TtsEngineManager.kt   warm OfflineTts singleton + clause streaming
  engine/ModelStore.kt         model import (.onnx, tokens.txt, .zip)
  engine/ClauseSplitter.kt     natural clause split for lookahead
  engine/LowLatencyAudioPlayer.kt  AudioTrack low latency test playback
  engine/KeepAliveService.kt   optional foreground keep-alive
  system/TrilingualTtsService.kt   Android TextToSpeechService
  system/CheckVoiceDataActivity.kt TTS data check
  system/GetSampleTextActivity.kt  TTS sample text
  system/TtsSettingsActivity.kt    engine configuration
  text/TrilingualTextRepair.kt canonical text repair
  text/TrilingualG2P.kt        three-language IPA G2P
```

## License

Sherpa-ONNX is Apache-2.0. Voice models have their own licenses; check the model
card before you ship an APK with a bundled voice.
