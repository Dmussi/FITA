<p align="center"><img src="app/src/main/res/drawable-nodpi/capybara.png" width="180" alt="FITA capybara holding a cartridge"></p>

# FITA

**Open a box. Pick a game. Play.**

In Brazil, a game cartridge is a *fita*. FITA is an Android frontend with a 3D shelf of game boxes: cardboard ones whose cartridge rises out, plastic cases that open like a book, disc cases. It plays games in your own emulators.

> This branch is the rebuild: a new app, written from the ground up. Today's FITA is on `main`. The plan is in [docs/REBUILD.md](docs/REBUILD.md).

## Try it

1. Install the preview APK. It is called **FITA Next** and sits beside FITA and D-Slot.
2. Cappy shows you around: choose your ROMs folder, with a folder per system inside (`gba`, `snes`, `psx`, ES-DE's names). Start > Settings > Set Up FITA Again brings her back.
3. Choose your ES-DE folder for artwork when FITA asks (or later: Start, then Artwork Folder). `downloaded_media` works too. Covers, back covers, spines, screenshots and disc scans go on the boxes. A game with no cover gets one printed with its title.

| Button | Does |
|---|---|
| Left, Right | Browse consoles, then games |
| A | Choose a console, open a box, then play |
| B | Put the game back, then back to the consoles |
| L1, R1 | Previous or next system |
| L2, R2 | Previous or next letter |
| Select | Emulator for this system |
| Start | Menu |
| X, Y | Favorite, search |
| L3, R3 | Quick Settings, visit Cappy |

On a dual-screen handheld the second screen opens by itself: the box, screenshots, logo and description of the game in front. Tap or swipe to turn its pages. Start > Second Screen turns it off.

## Art

- The bedroom, the capybara and the pictures of the Game Boy, Game Boy Color, Game Boy Advance, DS, 3DS, NES, Super Nintendo, Nintendo 64, Wii, PlayStation, PlayStation 2 and PSP were made by Diego Mussi with ChatGPT.
- The bedroom at other times of day is made from that painting (`tools/rooms`), and every sound is made by `tools/sounds/make.py`.
- The other consoles are photographs by [Evan Amos](https://commons.wikimedia.org/wiki/User:Evan-Amos), public domain (Neo Geo Pocket and WonderSwan: CC0).
- The Atari 2600 cartridge was made by Diego with ChatGPT.
- The DS, 3DS, Nintendo 64, Switch, PSP and disc faces were made by Diego and Claude for D-Slot, the cards and cartridge from Diego's own photos.
- **The Game Boy, Game Boy Color, Game Boy Advance, NES, Super Nintendo, Mega Drive, Master System, Game Gear, PC Engine, Lynx, Neo Geo Pocket and WonderSwan cartridges are from [slot. for Android](https://github.com/Baggio94/slot-for-android) by Baggio94**, a port of [slot.](https://slot-cfw.fyi/) by Brandon Kowalski, with artwork by [Markus](https://github.com/MarkusMaribu). They are used under the [GPL-3.0](art/carts/slot/LICENSE); see [art/carts/slot](art/carts/slot/README.md).
- Console names and designs belong to their makers. FITA isn't connected with them.

## Build

JDK 17, Android SDK 35 and Gradle 8.9: `gradle :core:test :app:assembleDebug`.
