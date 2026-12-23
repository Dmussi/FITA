<p align="center"><img src="app/src/main/res/drawable-nodpi/capybara.png" width="180" alt="FITA capybara holding a cartridge"></p>

# FITA

**Open a box. Pick a game. Play.**

In Brazil, a game cartridge is a *fita*. FITA is an Android frontend with a 3D shelf of game boxes: cardboard ones whose cartridge rises out, plastic cases that open like a book, disc cases. It plays games in your own emulators.

> This branch is the rebuild: a new app, written from the ground up. Today's FITA is on `main`. The plan is in [docs/REBUILD.md](docs/REBUILD.md).

## Try it

1. Install the preview APK. It is called **FITA Next** and sits beside FITA and D-Slot.
2. Press A and choose your ROMs folder, with a folder per system inside (`gba`, `snes`, `psx`, ES-DE's names).
3. Press Start, then Artwork Folder, and choose ES-DE's `downloaded_media`. Covers, back covers, spines, screenshots and disc scans go on the boxes. A game with no cover gets one printed with its title.

| Button | Does |
|---|---|
| Left, Right | Browse |
| A | Open the box, then play |
| B | Put it back |
| L1, R1 | Previous or next system |
| L2, R2 | Previous or next letter |
| Select | Emulator for this system |
| Start | Menu |

## Build

JDK 17, Android SDK 35 and Gradle 8.9: `gradle :core:test :app:assembleDebug`.
