# Voice Edit Keyboard

Dictate and fix text by voice on Android. Voice Edit Keyboard combines the [HeliBoard](HeliBoard/README.md) keyboard with [Parakeetype](Parakeetype/README.md) for on-device speech recognition. It runs on Android 12 or later and works offline once the speech model is installed.

## What this project adds

- **Voice correction in HeliBoard.** Tap the pencil and say the corrected word or phrase. HeliBoard replaces the matching text near the cursor when it finds a clear match. The toolbar shows what it heard and whether it applied the correction.
- **Adjustable pause in Parakeetype.** In Instant Mode, choose how long a pause ends a dictation session. The options are 1, 2, 3, 5, 8, and 10 seconds, with a default of 5 seconds.

## 1. Set up Parakeetype and HeliBoard

1. Install the APKs for both apps from this project. To build them locally, follow [Build the APKs](#build-the-apks).
2. Open **Parakeetype** and grant microphone access. Open **Install Model**, choose **Parakeet Ultra**, and tap **Download in browser**. Once the ZIP has downloaded (about 630 MB), tap **Import model file** and select it. Tap **Set as Active** if needed.
3. In Android settings, go to **Keyboard → On-screen keyboard** and enable **HeliBoard** and **Parakeetype**. The settings path may vary by device. Use the Android keyboard picker to choose **HeliBoard** for everyday typing. An APK built with `assembleDebug` appears as **HeliBoard debug**.
4. If your device offers a separate **Voice input** or **Speech recognition** setting, select **Parakeetype** there as well. The HeliBoard microphone button uses Android's voice keyboard shortcut, so keep Parakeetype enabled in the on-screen keyboard list. The pencil button calls Parakeetype's speech recognizer directly.
5. In Parakeetype, open **Microphone, Trigger & Layout** and turn on **Instant Mode** to start dictation as soon as you tap the microphone in HeliBoard. Set **Pause after speech** on the same screen. Once the pause ends, Parakeetype inserts the text and returns to HeliBoard.

## 2. Add the microphone and pencil to the toolbar

1. In HeliBoard settings, open **Toolbar → Toolbar mode** and select **Toolbar keys and suggestions**.
2. Open **Select pinned toolbar keys** and enable **Voice input** (microphone) and **Voice correction** (pencil). Both buttons appear next to suggestions when the toolbar is collapsed.
3. To show both buttons in the expanded toolbar, also enable them under **Select toolbar keys**. In **Toolbar keys only** mode, use that list.

Try the buttons in a regular text field, such as a note. If the microphone is missing or opens another voice keyboard, check that Parakeetype is enabled and turn off any competing voice input keyboard in Android's keyboard settings. If **Voice correction** is missing from the toolbar settings, check that you're using the HeliBoard build from this project.

## 3. Try dictation and voice correction

- **Dictate.** Tap the microphone and speak. With Instant Mode enabled, pause to finish dictation.
- **Correct.** Type `Hello, how's your pay?` in a note and leave the cursor nearby. Tap the pencil and say “day” to change `pay` to `day`. The first time, grant HeliBoard microphone access and tap the pencil again to start recording. Pause to finish or tap **Finish voice correction** above the keys.

## Build the APKs

The builds require JDK 17, Android SDK 37 (37.1 for Parakeetype), and Android NDK `28.0.13004108` for HeliBoard. Run these commands from the repository root in PowerShell.

```powershell
Push-Location HeliBoard
.\gradlew.bat assembleDebug
Pop-Location

Push-Location Parakeetype
.\gradlew.bat assembleDebug
Pop-Location
```

The APKs are in `HeliBoard/app/build/outputs/apk/debug/` and `Parakeetype/app/build/outputs/apk/debug/`.
