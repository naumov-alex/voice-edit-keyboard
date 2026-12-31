# Voice Edit Keyboard

Dictate and fix text by voice on Android. Voice Edit Keyboard combines the [HeliBoardEdit](HeliBoardEdit/README.md) keyboard with [TinyASRtype](TinyASRtype/README.md) for on-device speech recognition. It runs on Android 12 or later and works offline once the speech model is installed.

## What this project adds

- **Voice correction in HeliBoardEdit.** Tap the pencil and say the corrected word or phrase. HeliBoardEdit replaces the matching text near the cursor when it finds a clear match. The toolbar shows what it heard and whether it applied the correction.
- **Adjustable pause in TinyASRtype.** In Instant Mode, choose how long a pause ends a dictation session. The options are 1, 2, 3, 5, 8, and 10 seconds, with a default of 5 seconds.

## 1. Set up TinyASRtype and HeliBoardEdit

1. Install the APKs for both apps from this project. To build them locally, follow [Build the APKs](#build-the-apks).
2. Open **TinyASRtype** and grant microphone access. Under **Install Model**, choose **TinyASR (EN / RU / UK)**, tap **Import model file**, and select `tinyasr-en-ru-uk.zip` (about 39 MB). Tap **Set as Active**. Generate the ZIP with `python TinyASRtype/devtools/package-tinyasr.py`. Parakeet Ultra is also available on this screen via **Download in browser**.
3. In Android settings, go to **Keyboard → On-screen keyboard** and enable **HeliBoardEdit** and **TinyASRtype**. The settings path may vary by device. Use the Android keyboard picker to choose **HeliBoardEdit** for everyday typing.
4. If your device offers a separate **Voice input** or **Speech recognition** setting, select **TinyASRtype** there as well. The HeliBoardEdit microphone button uses Android's voice keyboard shortcut, so keep TinyASRtype enabled in the on-screen keyboard list. The pencil button calls TinyASRtype's speech recognizer directly.
5. **Instant Mode** is on by default. Tap the microphone in HeliBoardEdit to start dictating. After a pause, TinyASRtype inserts the text and returns to HeliBoardEdit. You can adjust **Pause after speech** under **Microphone, Trigger Mode & Layout**.

## 2. Use the HeliBoardEdit toolbar

On a new HeliBoardEdit installation, **Voice input**, **Clipboard**, and **Voice correction** appear on the right, next to the suggestions. HeliBoardEdit shows voice input when a voice keyboard is available and voice correction in supported text fields.

To customize the buttons, use **Toolbar → Select pinned toolbar keys** for the collapsed panel and **Select toolbar keys** for the expanded panel.

Try the buttons in a regular text field, such as a note. If the microphone is missing or opens another voice keyboard, check that TinyASRtype is enabled and turn off any competing voice input keyboard in Android's keyboard settings. If **Voice correction** is missing from the toolbar settings, check that you're using the HeliBoardEdit build from this project.

## 3. Try dictation and voice correction

- **Dictate.** Tap the microphone and speak. Pause to finish with Instant Mode, or tap TinyASRtype’s mic again to stop. When starting a recording manually in TinyASRtype, tap once to start and again to stop.
- **Correct.** Type `Hello, how's your pay?` in a note and leave the cursor nearby. Tap the pencil and say “day” to change `pay` to `day`. The first time, grant HeliBoardEdit microphone access and tap the pencil again to start recording. Pause to finish or tap **Finish voice correction** above the keys.

## Build the APKs

Use Android SDK 37 for HeliBoardEdit and 37.1 for TinyASRtype, and Android NDK `28.0.13004108` for both. TinyASRtype also requires CMake 3.22.1 and Rust (stable, with Cargo on PATH). Its Gradle wrapper uses JDK 25. Install the Rust targets before the first TinyASRtype build. Run these commands from the repository root in PowerShell.

```powershell
Push-Location HeliBoardEdit
.\gradlew.bat assembleDebug
Pop-Location

Push-Location TinyASRtype
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
.\gradlew.bat assembleDebug
Pop-Location
```

The APKs are in `HeliBoardEdit/app/build/outputs/apk/debug/` and `TinyASRtype/app/build/outputs/apk/debug/`.
