# 7800.emu: an Atari 7800 emulator for Android 5.0+

Emulation: libretro's port of ProSystem (GPL-2.0). This app is the Android front end.
Not affiliated with Atari. No games or BIOS included.

## Get the APK without installing anything
1. Create a free GitHub account and a new repository.
2. Upload the *contents* of this folder, including the hidden `.github` folder.
   (If the web upload skips it, use "Add file > Create new file", name it
   `.github/workflows/build.yml`, and paste the contents in.)
3. Open the Actions tab, run "Build APK", then download the `7800.emu-apk` artifact.
4. Unzip it, copy the APK to your device, allow "Unknown sources", and install.

## Build on a computer
    git clone https://github.com/libretro/prosystem-libretro core
Open the folder in Android Studio, or run `gradle assembleDebug` (JDK 17, Gradle 8.7).

## Playing
Load picks an unzipped .a78 file. Save/Restore is one save slot, cleared when you load a new game.
Gamepads work: A/B fire, Select, Start (pause), Y (reset).
Controls hide when a gamepad connects and return when it disconnects. Tap Hide to hide them yourself; tap the screen to show them.

## If you share the APK
The core is GPL, so share the source along with it.
