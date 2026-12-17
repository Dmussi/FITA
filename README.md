<p align="center"><img src="app/src/main/res/drawable-nodpi/capybara.png" width="180" alt="FITA capybara holding a cartridge"></p>

# FITA

**Open a case. Pick a game. Play.**

In Brazil, a game cartridge is a *fita*. FITA brings the ritual of opening a game box to Android handhelds.

A standalone Android frontend in Kotlin, with an original Canvas shelf and hinged game cases. The package app.mussi.fita installs beside D-Slot. No emulator, games or game art are bundled.

## Build

Open this directory in Android Studio with JDK 17, SDK 35 and Gradle 8.9, or run `gradle :app:testDebugUnitTest :app:assembleDebug` from this folder. The project does not bundle a Gradle wrapper. The included GitHub Actions workflow can build a debug APK when this folder is used as its own repository root.

## First run

1. Press A and choose the parent of your system folders. Use immediate subfolders named gba, gb, gbc, nes, snes, n64, nds, 3ds, psx or psp. The first version reads files directly inside each system folder.
2. Press Start and select the ES-DE downloaded_media directory. Match the ROM filename without its extension under each system's covers, physicalmedia and screenshots folders. For example, gba/Orbit.gba pairs with gba/covers/Orbit.png. Missing art uses title-based placeholders.
3. Browse with left and right or swipe. L1 and R1 change systems. A opens the box, then A launches. B or a tap on the inside lid closes it.
4. Select an emulator on first launch. Start also offers per-system and per-game choices. The Android picker relies on apps accepting ACTION_VIEW with a content URI. Standalone emulators that require custom intents still need dedicated adapters.
5. Enable the companion from Start on a dual-screen handheld. Tap the companion to cycle media. Android must allow secondary activities. Another app taking over that display can still cover the companion.

## RetroArch

Install the core matching the system in Catalog.kt first and grant RetroArch access to the ROM folder. The two direct choices use standard RetroArch or AArch64 package names and default paths on the primary Android user. Custom paths and cloud providers are not supported. The frontend does not alter saves or emulator settings.

## Device checks still needed

Check physical button mapping, case perspective, art alignment, ROM launches, display assignment, returning from gameplay and process recreation on real hardware. No scrape service or offline guide reader is included in this first build.
