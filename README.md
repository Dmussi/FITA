<p align="center"><img src="app/src/main/res/drawable-nodpi/capybara.png" width="180" alt="FITA capybara holding a cartridge"></p>

# FITA

**Switch artwork** — Rescan the library to use titles and icons embedded in Peanuts Native NUP v1 packages. FITA reads only the package headers and base metadata, leaving game files unchanged. Local covers take priority. For full covers choose Start > Library & folders > Download missing artwork > TheGamesDB > Switch · Missing covers only. This mode requests cover links with each search and skips screenshots. For an ID-only filename without a title, select the game and use This game to enter its name. The results dialog shows the allowance reported by TheGamesDB when available.

**Setup wizard** — On first run FITA walks through setup on one checklist page: your ROMs folder, the games it found by system, box art (ES-DE's downloaded_media, a download, or later), the emulators it found, and the companion screen on two-screen handhelds. Each step ticks green when it's done. Start > Library & folders > Setup wizard opens it again.

**From D-Slot** — Hold Start (or choose Start > Quick settings) for Quick Settings: Wi-Fi, Bluetooth, Do Not Disturb and companion-screen toggles, brightness and volume bars, and your Android notifications (after you allow notification access). Start > Random game jumps to a game at random. In Library, Collections ▾ shows your own collections, and X on a game puts it in or takes it out of them. The companion's Stats page charts the selected game's play over the last seven days. Start > Game & emulators > Screenshots shows screenshots taken while that game played from FITA, after you allow access to pictures.

**Start > Get Apps** opens the Obtainium Emulation Pack. L1/R1 change categories. Select an app to review its source before downloading. Android handles the installation confirmation. Installed apps and updates depend on Android package visibility. Only add sources you trust.

**Start > Community** shows the Retro Handhelds GotX club picks, matches titles to your library, and links to the monthly article and Discord. The last successful list is available offline.

Get Apps adapts AppStore.kt and AppSources.kt from [D-Slot](https://github.com/Dmussi/d-slot/tree/865e82a10e842b8463480d99630c46ef47c3f58f/android/app/src/main/java/com/dmussi/dslot) under [GPLv3](app/src/main/assets/D-Slot-LICENSE.txt). Community reads D-Slot's public gotx.json feed.

### Release maintainer setup

In FITA repository Actions secrets, set `SCREENSCRAPER_DEV_ID`, `SCREENSCRAPER_DEV_PASSWORD`, `SCREENSCRAPER_SOFTNAME` and `THEGAMESDB_API_KEY`. These are client credentials bundled into release builds and extractable from the APK. Only use credentials approved for distribution. Never supply a personal password, private server key or signing key here. Build a new signed release after changes. Debug builds omit these settings. Users can still use Libretro or set their own keys via Manage credentials if a release lacks shared access.

In Library, press L2 or R2 or tap **Flip** to turn a closed box. Press either trigger again or B to return to the front. A turns it forward and opens it. Single shelf, multiple shelves and grid support flipping. The cartridge view shows loose media. Add matching back and spine images under each system's backcovers and spines folders. Missing back scans use a summary panel.

The Systems view also uses Evan Amos public-domain photos for Game Gear, Mega Drive / Genesis, Master System, PC Engine and PlayStation from [D-Slot's photo collection](https://github.com/Dmussi/d-slot/blob/865e82a10e842b8463480d99630c46ef47c3f58f/assets/consoles/photos/PHOTOS.md). The [Atari 2600 photo](https://commons.wikimedia.org/wiki/File:Atari-2600-Wood-4Sw-Set.png) is by Evan Amos, public domain. Controller navigation stays on the primary display. Tap or swipe on the companion.

For GameCube use a `gc`, `ngc` or `gamecube` folder (ISO, GCM, RVZ, GCZ, CISO, WIA, TGC or M3U). For Nintendo Switch use `switch` or `nsw` (NSP, XCI, NRO, NSZ or XCZ). Rescan after adding games. Peanuts Native .nup files open with Peanuts Native or Banana Native, independently of your other Switch emulator. FITA can also scan a Switch folder selected directly. Launch support depends on your installed emulator and file format.

FITA prefers full media scans. Missing scans can use local artwork with [D-Slot assets](https://github.com/Dmussi/d-slot/tree/865e82a10e842b8463480d99630c46ef47c3f58f) from `tools/disc-mould/renders` (N64 and Switch shade PNGs), `tools/ds-mould/renders` (NDS and N3DS shade PNGs), `assets/home/gc_neutral.png` and `assets/consoles/photos` (GC and SWITCH WebPs).

The UMD shell in `app/src/main/assets/umd.png` is the unmodified [D-Slot PSP render](https://github.com/Dmussi/d-slot/blob/865e82a10e842b8463480d99630c46ef47c3f58f/tools/disc-mould/renders/psp_shade.png). The D-Slot GPLv3 license is included in `app/src/main/assets/D-Slot-LICENSE.txt`.

**Open a case. Pick a game. Play.**

In Brazil, a game cartridge is a *fita*. FITA brings the ritual of opening a game box to Android handhelds.

[Download the latest signed FITA.apk](https://github.com/Dmussi/FITA/releases/latest/download/FITA.apk) · [Release notes and checksums](https://github.com/Dmussi/FITA/releases/latest)

FITA is an Android frontend with a shelf of hinged game cases. It uses your own emulators, games and artwork.

## Install and update

Open FITA.apk on Android. Stable FITA uses `app.mussi.fita.launcher` and installs beside D-Slot and the early FITA prototypes. Choose your folders once in the new app. You can keep the prototype until you have checked your library.

FITA checks GitHub on launch or resume at most once a day after a successful check. Press Start and choose **Check for updates** anytime. Confirm the download, allow installs from FITA if prompted, then tap Update in Android. The updater validates the release checksum, package, version and signing certificate. It sends no game list to GitHub. If a check fails, use the direct download above.

## Bedroom and companion

Home uses the handheld's local clock to warm the window at dawn and bring up the lamp at dusk. The curtains, CRT and dust move on the bedroom backdrop. Press Start for separate **Room motion**, **Navigation sounds**, **Case sounds** and **Touch feedback** controls. If fan art is enabled, choose **Always show the ’90s bedroom** to see the room for every game.

The companion uses local media. For a game named `snes/Orbit.sfc`, place a matching clip in `downloaded_media/snes/videos/Orbit.mp4`. Swipe to the second dot on Media and tap the center for full screen. FITA also checks the trailers folder when videos has no match. A supported clip loops silently, with a screenshot as fallback. MP4, WebM, MKV and M4V playback depends on the device's codecs.

Guide shows a short description when the system's ROM folder contains a `gamelist.xml` with a matching game path and description. For example, put this in `snes/gamelist.xml` for Orbit.

```xml
<gameList>
  <game>
    <path>./Orbit.sfc</path>
    <desc>Explore a lost moon and guide the crew home.</desc>
  </game>
</gameList>
```

Choose **Rescan library** after adding files. Stats includes launch count, last launch date, recent position and favorite status.

## Maintainers

Increase versionCode and versionName together and push a matching vX.Y.Z tag. The release job signs with the existing FITA_SIGNING_KEY and FITA_SIGNING_PASSWORD Actions secrets. Preserve this signing key for future releases. Never commit it to source control.

## Build

Open this directory in Android Studio with JDK 17, SDK 35 and Gradle 8.9, or run `gradle :app:testDebugUnitTest :app:assembleDebug` from this folder. The project does not bundle a Gradle wrapper. The included GitHub Actions workflow can build a debug APK when this folder is used as its own repository root.

## First run

1. Press A and choose the parent of your system folders. Use immediate subfolders named gba, gb, gbc, nes, snes, n64, nds, 3ds, psx, psp, megadrive, genesis, mastersystem, gamegear, atari2600 or pcengine. GameCube (gc) and Switch (switch) are also supported. Put files directly in system folders. Switch also searches up to three subfolder levels.
2. Press Start and select the ES-DE downloaded_media directory. Match the ROM filename without its extension under each system's covers, physicalmedia and screenshots folders. For example, gba/Orbit.gba pairs with gba/covers/Orbit.png. Missing art uses title-based placeholders.
3. Browse with left and right or swipe. L1 and R1 change systems. A opens the box, then A launches. B or a tap on the inside lid closes it.
4. Select an emulator on first launch. Start also offers per-system and per-game choices. The Android picker relies on apps accepting ACTION_VIEW with a content URI. Standalone emulators that require custom intents still need dedicated adapters.
5. On a dual-screen handheld the companion opens automatically when FITA finds an active public second display. Press Start and select **Automatic companion** to switch it off or back on. FITA remembers your choice. Tap the companion to cycle media. Android must allow secondary activities. Another app taking over that display can still cover the companion.

## Home, Systems and Library

FITA opens in a Brazilian ’90s bedroom. When a screenshot is available, Home shows it on the CRT. To switch to game-specific backgrounds, open Start and choose **Use game fan art when available**. This reads the ES-DE fanart and marquees folders alongside covers, physicalmedia and screenshots. A missing background falls back to the room.

Tap the header tabs or use Up, Down or Select to change views. Home lists recently launched games, or a first selection from your library. Choose a cover with Left or Right, then press A to launch. In Systems, select a console and press A to open its shelf. From Library, press A to open a case, then A to play or B to close.

The companion tabs are Media, Guide and Stats. To open a PDF in FITA, put a matching file in the system's manuals directory under downloaded_media. For example, gba/Orbit.gba uses gba/manuals/Orbit.pdf. Press X inside a case or open the Guide tab on the companion. Stats estimates playtime from the time FITA loses focus after a game launch until it resumes. Menus and other apps can count. Deep sleep, sessions shorter than three seconds, sessions over 24 hours and sessions interrupted by FITA restarting are excluded.

## Finding games

| Control | On the shelf | In the library |
| --- | --- | --- |
| X | Open the library grid | |
| D-pad | Browse games | Move between covers and controls |
| A | Open the case, then launch | Select a game and return to its case on the shelf |
| B | Close the case | Return without changing games |
| Y | Toggle a favorite | Toggle the highlighted favorite |
| L1 / R1 | Previous or next system | |
| Start | Settings and update checks | |

Tap **Library** or the center of the top bar for touch browsing. Hold a cover in the grid to add or remove a favorite. Choose **Systems** to narrow the results. Search matches filenames and systems, so you can include a region or search for a title without accents. **Clear** clears both the search and the system filter.

**Recent** lists the last 30 distinct games sent to an emulator or the Android app picker. It cannot tell whether a game subsequently loaded. Favorites and history stay on this device. Changing your ROM folder can change the file identifiers used by both lists.

The lower screen remembers its last view. When a physical media image is missing, FITA can use your cover to illustrate a cartridge or disc. If your media folder becomes unavailable, the library can still open with placeholder art. Reconnect downloaded_media in Settings to restore artwork.

## Collection controls

- Press Start and choose Library view or Box size. Select cycles tabs. In multi-row views the D-pad moves between games and swiping changes pages.
- Press L3 or tap A–Z to jump within the current system. Press R3 or tap the title to inspect a game. Tap the box or use Left and Right to turn it. Add matching images in backcovers and spines under each system in downloaded_media.
- Add developer, genre, releasedate and rating (0 to 1) alongside desc in gamelist.xml. Rescan after adding files. FITA uses local artwork and descriptions.
- Swipe through cover, screenshot or video, cartridge, back and spine on the second display. Tap the center to inspect media. Tap a full-screen video to close it.
- In a manual, swipe or use L1 and R1 to turn pages. Tap Zoom and drag to pan.
- Start offers emulator choices for the current system or just the current game. Game choices take priority. Android handlers are apps registered for the file type and may include non-emulators. RetroArch core choices are suggestions. FITA cannot enumerate the installed cores.

## RetroArch

Install the core selected in FITA first and grant RetroArch access to the ROM folder. The two direct choices use standard RetroArch or AArch64 package names and default paths on the primary Android user. Custom paths and cloud providers are not supported. The frontend does not alter saves or emulator settings.

## Device checks still needed

Check physical button mapping, case perspective, art alignment, ROM launches, display assignment, returning from gameplay and process recreation on real hardware. No online scraping is required.

## Optional artwork downloads

Choose Start > Library & folders > Download missing artwork. Select a source, then one game, one system or all supported games. Keep FITA open. Stop retains completed files. Existing local artwork takes priority.

- [Libretro](https://github.com/libretro-thumbnails) needs no key. It checks covers and screenshots by filename and excludes Switch.
- [ScreenScraper](https://www.screenscraper.fr/webapi2.php) asks for your personal username and password when the release includes FITA developer access. Searches include Switch and can return a cover, screenshot and physical media scan.
- [TheGamesDB](https://api.thegamesdb.net/) opens without a prompt when the release includes its client key. Searches include Switch and can return a front cover and screenshot. A batch requests a platform list, a search per game and an image list per match.

The two account-based providers use your quota. Start with one game and edit its title if necessary. FITA sends the title and platform to your chosen service over HTTPS. Game files and paths stay on the device. Personal credentials are encrypted using Android Keystore. Use Manage credentials to change or forget them. Clearing app data or uninstalling removes credentials and downloaded artwork.
