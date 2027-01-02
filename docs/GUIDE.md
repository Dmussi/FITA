<p align="center"><img src="../app/src/main/res/drawable-nodpi/capybara.png" width="150" alt="Cappy the capybara holding a FITA cartridge"></p>

# The FITA guide

Everything FITA does, in the order you'll want it.

- [Get started](#get-started)
- [Buttons](#buttons)
- [The shelf](#the-shelf)
- [Covers and artwork](#covers-and-artwork)
- [Emulators](#emulators)
- [The second screen](#the-second-screen)
- [Built-in emulators](#built-in-emulators)
- [Game guides](#game-guides)
- [Favorites, collections and your profile](#favorites-collections-and-your-profile)
- [RetroAchievements](#retroachievements)
- [Your saves](#your-saves)
- [RomM](#romm)
- [Get Apps](#get-apps)
- [Quick Settings](#quick-settings)
- [Look and Sound](#look-and-sound)
- [Cappy](#cappy)
- [GammaOS Nano](#gammaos-nano)
- [Fill the black bars](#fill-the-black-bars)
- [When something doesn't work](#when-something-doesnt-work)
- [What FITA sends, and where](#what-fita-sends-and-where)

## Get started

1. Download **FITA.apk** from [the latest release](https://github.com/Dmussi/FITA/releases/latest) and open it on your device. Android asks you to allow installing from your browser the first time.
2. Cappy shows you around. Choose your **ROM folder**: the one with a folder for each system inside.
3. Choose your covers, look at your emulators, pick a room. You can skip any step.

Want to see it again? **Start > Settings > Set Up FITA Again**.

![Cappy's setup](pictures/setup.jpg)

### Folders FITA knows

One folder per system, by any of these names. Upper and lower case don't matter.

| System | Folder | Files |
|---|---|---|
| Game Boy | `gb`, `gameboy` | gb, zip, 7z |
| Game Boy Color | `gbc`, `gameboycolor` | gbc, zip, 7z |
| Game Boy Advance | `gba`, `gameboyadvance` | gba, zip, 7z |
| NES | `nes`, `famicom`, `fc` | nes, fds, unf, zip, 7z |
| Super Nintendo | `snes`, `sfc`, `superfamicom`, `supernintendo` | sfc, smc, zip, 7z |
| Nintendo 64 | `n64`, `nintendo64` | n64, z64, v64, zip, 7z |
| Nintendo DS | `nds`, `ds` | nds, zip, 7z |
| Nintendo 3DS | `3ds`, `n3ds` | 3ds, cci, cxi, app, 3dsx, and Azahar's compressed zcci, zcxi, z3dsx |
| GameCube | `gc`, `gamecube`, `ngc` | iso, gcm, rvz, gcz, ciso, wia, tgc, m3u |
| Wii | `wii` | iso, rvz, gcz, ciso, wia, wbfs, wad, m3u |
| Nintendo Switch | `switch`, `nsw`, `ns` | nsp, xci, nro, nsz, xcz, nup |
| Master System | `mastersystem`, `sms` | sms, zip, 7z |
| Mega Drive / Genesis | `megadrive`, `genesis`, `md` | md, gen, bin, smd, zip, 7z |
| Game Gear | `gamegear`, `gg` | gg, zip, 7z |
| Dreamcast | `dreamcast`, `dc` | gdi, cdi, chd, m3u, cue |
| PlayStation | `psx`, `ps1`, `playstation` | pbp, chd, cue, m3u, iso |
| PlayStation 2 | `ps2`, `playstation2` | cso, gz, chd, cue, m3u, iso |
| PSP | `psp` | iso, cso, pbp, chd |
| PC Engine / TurboGrafx-16 | `pcengine`, `pce`, `tg16`, `turbografx16` | pce, chd, cue, zip, 7z |
| Atari 2600 | `atari2600`, `2600` | a26, bin, zip, 7z |
| Atari Lynx | `atarilynx`, `lynx` | lnx, zip, 7z |
| Neo Geo Pocket | `ngp`, `ngpc`, `neogeopocket` | ngp, ngc, zip, 7z |
| WonderSwan | `wonderswan`, `ws`, `wonderswancolor`, `wsc` | ws, wsc, zip, 7z |

Games can also be one or two folders deeper, like `psx/Game Name/Game Name.cue`.

### More than one ROM folder

Games on the device and on a card? **Settings > Games and Artwork > ROM Folders > Add Another Folder**, as many as you like. Their games stand on one shelf, and a game that lies at the same place in two folders is there once. While a card is out its games stay on the shelf in grey. You can still open a box and look inside, but the game can't be played. They get their colors back when the card does.

## Buttons

| Button | On the consoles | On the shelf | With a box open |
|---|---|---|---|
| **Left, Right** | Next console | Next game | |
| **A** | See its games | Open the box | Play, and again to skip |
| **B** | | Back to the consoles | Put the game back |
| **X** | Screen saver, or what you choose | Favorite | |
| **Y** | Search | Search | Read the manual |
| **L1, R1** | Shelf, Profile, My Games, Community, Apps | Next system | Turn the box round |
| **L2, R2** | | Next letter | |
| **Select** | Emulator | Emulator | |
| **Start** | Menu | Menu | Menu |
| **L3** | Quick Settings | Quick Settings | Quick Settings |
| **R3** | Visit Cappy | Visit Cappy | |

**Settings > X on the Consoles** changes what **X** does there: the screen saver, your apps, a visit to Cappy, or nothing.

Everything works by touch too. Swipe to browse, tap to open, tap the name at the top left for the menu.

## The shelf

First you choose a console, then its games come out as boxes. Cardboard boxes fold open and the cartridge rises out. Plastic cases open like a book. Disc cases have a clear lid. Press A once more and the game goes in, and your emulator starts.

On the **NES, Super Nintendo, Nintendo 64, GameCube, Wii, Master System, Mega Drive, Dreamcast, PlayStation, PlayStation 2, PC Engine and Atari 2600** the real console comes onto the shelf, takes the game and switches on, and the television shows its title screen. The **Game Boy, Game Boy Color, Game Boy Advance, DS, 3DS, Switch, PSP, Game Gear, Lynx, Neo Geo Pocket and WonderSwan** show it on their own screens. Press **A** again to skip to the game, or **B** to take it back out before the screen comes on.

![A cartridge going in](pictures/play.gif)

![A box, open](pictures/open.jpg)

New games in your folder? **Settings > Games and Artwork > Scan for Games**.

## Covers and artwork

FITA uses artwork from three places, yours first:

- **Your ES-DE artwork.** Choose your ES-DE folder, or the `downloaded_media` folder inside it. Covers, back covers, spines, screenshots, title screens, logos, fan art and pictures of the cartridges all find their place. Descriptions come from `gamelist.xml`.
- **The internet.** **Settings > Games and Artwork > Get Missing Covers** finds covers and screenshots in the libretro project's collection, and what that doesn't have in the [LaunchBox Games Database](https://gamesdb.launchbox-app.com), with the backs and spines of the boxes. **Get Backs and Spines** does the same for games that only have a cover. It's free and needs no account. It works best when your files have full names, like `Game Title (USA).gba`.
- **ScreenScraper.** **Settings > Games and Artwork > ScreenScraper** signs you in with your own free account from [screenscraper.fr](https://www.screenscraper.fr). It then finds what is missing, one system at a time or all: covers, spines, backs, whole cartridges, screenshots, title screens and descriptions. A game takes some seconds and your account has a daily limit, but you can stop at any time and go on later. For one game, open its menu and choose **Get Artwork**. If ScreenScraper doesn't know the file, as with many ROM hacks, choose **Search by Name** there and pick the game whose artwork it should have. Your password is kept encrypted on your device. FITA asks for as many things at once as your account may: ScreenScraper decides how many, and the page says so.

**The box in your hands.** With a box open, **R1** shuts it and turns it round, so you can read its back. **Y** opens the game's manual over the whole screen, and its first page lies in the lid from then on. FITA takes manuals from your ES-DE `manuals` folder, or gets one from ScreenScraper the first time you ask. In a manual, **L1** and **R1** turn the pages, **A** zooms and **B** closes it.

A game without a cover gets a box with its name printed on it.

### Taking your artwork to another device

**Settings > Games and Artwork > Where FITA Keeps Artwork** puts everything FITA fetched in a folder called `FITA/artwork`, on the device or on its memory card: covers, spines, screenshots, manuals, descriptions and what you picked by name.

1. Choose **Device storage** or **Memory card**. FITA moves your artwork there. If you use ES-DE's artwork, FITA asks whether to bring that too: **Everything** copies the pictures, manuals and descriptions of your games into the same folder. Your ES-DE folder stays as it is, so the copy takes extra room.
2. Bring the folder to the other device: with the card, with a cable, or as a Syncthing folder.
3. On the other device, choose the same place. FITA uses what it finds, and fetches only what is missing.

Your game files need the same names on both devices.

Moved it already, or got new artwork in ES-DE since? **Copy ES-DE Artwork Here**, in the same menu, copies what isn't there yet.

### Games on more than one disc

A game on several discs is one box. FITA knows them by their names, like `Orbit (USA) (Disc 1).chd` and `Orbit (USA) (Disc 2).chd`, or by an `.m3u` list with the game's name.

- With a [built-in emulator](#built-in-emulators), all discs are in. When the game asks for the next one, tap **Disc 1 of 2** twice on the Game controls page.
- With another emulator, FITA starts disc 1. To start with another one, choose **Start With Another Disc** in the menu.

## Emulators

FITA opens each game in an emulator you have installed, or plays it itself with one of its [built-in emulators](#built-in-emulators). Press **Select** on a system to choose which one, or **Get More** to install another.

It knows RetroArch, and these on their own:

| System | Emulators |
|---|---|
| Game Boy, Game Boy Color | Pizza Boy GB |
| Game Boy Advance | Pizza Boy GBA |
| Nintendo 64 | Joey64, M64Plus FZ, Mupen64Plus AE, Gopher64 |
| Nintendo DS | melonDS, melonDS Nightly, WatermelonDS, DraStic, Pizza Boy DS |
| Nintendo 3DS | Azahar, Azahar RF, Lime3DS, Borked3DS, Citra MMJ |
| GameCube, Wii | Dolphin, Dolphin MMJR |
| Nintendo Switch | Eden, Eden Nightly, Eden Duo, Lemon, Citron, Sudachi, Yuzu, Peanuts Native |
| Dreamcast | Flycast, Redream |
| PlayStation | DuckStation, ARMSX1 |
| PlayStation 2 | NetherSX2 / AetherSX2, NetherSX2 Turnip, ARMSX2, ARMSX2 Nightly |
| PSP | PPSSPP |

**Peanuts Native** makes Switch games into Android ones. Choose it as the Switch's emulator and FITA hands it every Switch game: it plays the ones it has built, and offers to build the others. With another emulator chosen, only the games it built (`.nup` and `.nutshell`) go to it. The boxes of games it built have a golden **N**. To see games it keeps in its own storage, open Peanuts Native's **Settings > Library > Add folder > Frontend**, pick your `switch` folder, and scan for games again in FITA. A Switch game's updates and add-ons aren't boxes of their own.

RetroArch cores are all listed, since Android doesn't let FITA see which ones you have. If one doesn't start, download that core inside RetroArch first.

## The second screen

On a dual-screen handheld the second screen opens by itself. It shows the box, screenshots, logo, description, guide and achievements of the game in front. Tap or swipe to turn the page. During a game it keeps showing that game's guide and achievements.

**Cappy keeps you company there while you play.** She has a game of her own, eats, plays and naps. When you unlock an achievement she jumps for joy, usually within a minute, and gets coins for it. You need to be signed in to RetroAchievements in FITA and in your emulator. Tap her to pet her, or tap the floor and she comes to you. Swipe for the other pages. If you'd rather not have her there, turn off **Settings > Cappy While You Play**.

![The second screen](pictures/second.jpg)

**Settings > Change the Artwork There** turns the pictures by itself: stay on a game for 5, 10, 20 or 30 seconds, and the second screen goes on to its next picture, and the next. It's off until you choose a time. It goes on while you play, if a picture is what you left there. A guide, the achievements and Cappy stay where they are.

### The device page

Swipe on to **Device**, on the shelf or during a game. It shows the clock, the battery, how fast and how hot the chip is, and the memory, with sliders for brightness and volume. What your device doesn't let FITA read isn't shown.

- The first time you move the brightness, tap the line that appears and allow FITA to change it.
- **Sleep Screen** makes the second screen dark while you play. Touch it to wake it.
- On **GammaOS** you can also change the performance, the fan, the equalizer and the shader there, and give each screen its own brightness.
- On **Retroid's and AYN's devices with two screens**, such as the Pocket Duo family and the Thor, there is a brightness and a volume for each screen. The system keeps these from apps, so FITA uses the service that Retroid and AYN put on the device for it, and only for these two.

### Game controls

While you play in RetroArch, the second screen has a **Game controls** page beside the guide: pause, fast forward, save and load a state, change the slot, take a screenshot, open RetroArch's menu, restart or quit. Loading, restarting and quitting take two taps.

The built-in emulators can do this already. RetroArch's own app has to listen first, and **RetroArch 1.22.2 and older can't do that on Android**: the switch is in its menu, but it does nothing and isn't remembered. You need a newer one. Until the next stable version is out, that is the nightly version from [RetroArch's site](https://buildbot.libretro.com/nightly/android/).

Then turn on **Settings > Network > Network Commands** in RetroArch, check that the port is **55355**, and close it once.

Turn it off or on in **Settings > Second Screen**.

## Built-in emulators

FITA can play many systems by itself, with nothing else to install. In a game's or a system's emulator list, choose one marked **(Built In)**. When no other emulator is installed, FITA uses it on its own.

- The first time you play a system, FITA gets its emulator from the internet. After that it works without.
- Android asks once to let FITA reach your files, so it can read your games and write their saves.
- It uses the same **RetroArch** folder as RetroArch's own app for saves, save states, BIOS files (`system`) and each core's settings.
- **Start + Select** opens the emulator's menu. On a device with one screen it opens **FITA's controls** over the game instead: save states, speed, **Shader**, your guide, and the emulator's menu too. The game waits while they are open, and still shows what you change. Move with the D-pad, choose with **A**, go back with **B**. On a slider, left and right move it, and **L1** and **R1** move it faster. To get the emulator's menu right away, change **Settings > Start + Select in Games**.
- On a second screen, the **Game controls** page has your save states as pictures. Tap one, then **Save** or **Load** (Load takes two taps). The buttons below pause, go fast or slow, mute, take a screenshot, restart and open the emulator's menu.
- The page shows the game's frames a second. **FPS on Top** shows them over the game too.
- **Shader** shows how your game would look on other screens: **Clean**, **Grid**, **Dots**, **LCD**, **Scanlines** and **CRT**, each on a picture of the game you're playing. The line in the middle has the game without a look on the left and with it on the right, and the round glass shows its pixels up close. With a finger you can move both. **L1** and **R1** go through the looks, **L2** compares while you hold it, **R2** shows the whole screen, and **A** uses the look.
- The sliders beside the picture change that look: its strength, **Color**, **Shadows** and **Warmth**. The small mark is where each one started, and **X** puts them all back. **Y** changes between **Every Game** of the system and only **This Game**. **New** keeps your settings as a look of your own, which you can use with any system.
- **More**, at the end, has all of RetroArch's shaders. Choose one and you see it on your game, with a slider for everything it can change. FITA gets it from the internet the first time. With [the black bars filled](#fill-the-black-bars), looks and shaders go on the game and not on the reflection.

Inside is RetroArch, built from its own source (`tools/retroarch/build.sh`).

## Game guides

Stuck? Choose **Guide** in the menu, or the Guide page on the second screen. Find a walkthrough on the web, open it, and keep it. FITA saves a copy for reading without internet, in a clean page with your text size, and remembers where you left off.

**With one screen** you can read it during a game too. Turn on **Settings > Guide Button in Games** and let FITA show over other apps when Android asks. A small Cappy then waits at the edge of every game you start from FITA. Tap her for the guide, and press **B** or close it to play on. Drag her where she's not in the way, or onto the ✕ to put her away until the next game. Some emulators keep running while the guide is open, so pause first if you're in danger.

## Favorites, collections and your profile

- **X** makes a game a favorite. Cappy approves.
- **Menu > Collections** puts it in collections of your own. Favorites, collections and Recently Played stand on the first shelf, beside your consoles.
- **Your profile** is right on the home screen: **L1** and **R1** go from the shelf to Profile, My Games, Community and Apps. From a console's games, use **Menu > Profile**. There **Y** changes your name and your face.
  - **Profile:** how long you played, day by day and game by game, your streak, and your RetroAchievements points.
  - **My Games:** what you're playing, your backlog, and what you've beaten, completed or dropped. Set it with **Menu > Status** on a game. A game you play for half an hour goes to Playing by itself.
  - **Community:** the games of the month, see below.

All of it stays on your device.

### Games of the month

**Menu > Community** shows what the [Retro Handhelds](https://retrohandhelds.gg) Discord is playing this month. GotX is its game club: a few games each month, picked by its members. FITA shows which of them are on your shelf, and **A** takes you there. The list is read once a day from the club's own post.

**Cappy's challenge:** beat one of them and set it to Beaten (**X** on the Community page, or **Menu > Status**). You get the month's badge on your profile: bronze for one game, silver for two, gold for three, and the paw for the quarter's long one. Cappy gets a gold medal to wear, and coins: 30 for a game of the month, 50 for a game of the quarter, 10 for a short one.

![Play time](pictures/time.jpg)

## RetroAchievements

**Settings > Accounts > RetroAchievements.** Type your username and the Web API Key from [your settings there](https://retroachievements.org/settings). FITA shows each game's achievements and which ones you have. You earn them in the emulator, so sign in there too.

## Your saves

**Menu > Sync Saves.** To carry saves between devices, use **one** of these:

- **Google Drive**, the simplest: sign in once on each device. They needn't be on together.
- **Device to Device**, with no account and no cloud: your devices send each other the files over your Wi-Fi. They have to be on together.
- **Syncthing**, the same with every setting, also for a computer.
- **RomM**, if you have a server. It keeps saves by game: turn it on there and add the folders where your emulators keep their saves.

### Google Drive

**Sync Saves > Google Drive.** FITA shows an address and a short code. Open the address on your phone or computer, type the code and sign in. If Google shows a box for Drive, tick it. Do the same on your other devices, with the same Google account.

Then choose your folders, as in Syncthing:

1. On the first device, **Add Folder**: RetroArch's `saves`, its `states`, another emulator's folder, any you like. FITA copies all of it to **FITA Saves** in your Drive.
2. On the next device the folder is in the list as **In Drive, Not Here**. Choose it, and the folder it belongs in there. That can be one you already use: the two are put together.

Each folder has an **ID**, as in Syncthing, the same on every device. You can type your own when you add it. Typing one that is in your Drive joins that folder.

From then on they are the same on every device: new, changed and deleted files go both ways, subfolders too. FITA looks when it opens, before a game and after it. **Sync Now** does it at once.

- It works with every emulator whose save folder you can choose, and with save states. A state only loads in the emulator that made it, often the same version, so use the same one on each device.
- RetroArch may sort saves by content folder or by core. Have it do the same on each device.
- When two devices changed the same file, the newer one is used and the other stays beside it, with `sync-conflict` in its name.
- What was replaced or deleted by a sync is kept for 30 days in `.fita-old` in that folder, and in Drive's trash.
- FITA can only see the files it made. Everything else in your Drive stays closed to it, and a file you put in FITA Saves by hand isn't seen either. No password is typed in FITA.
- Android keeps `Android/data` closed to other apps. Have the emulator save somewhere else.
- **Sign Out** and **Remove** delete nothing, here or in your Drive.

### Device to Device

**Sync Saves > Device to Device > Turn It On**, on both devices, on the same Wi-Fi. Allow FITA to reach your files.

1. **Pair a Device** on both. Each shows a code, the same on both screens. Choose it on both.
2. **Add Folder** on one of them. The other asks where it belongs there. That can be a folder you already use.

From then on the folders are the same on both, whenever both are on with FITA open. FITA waits a moment for the newest files before a game, and sends yours after it.

- Files go straight from device to device, encrypted, and stay on your network. No server hears of your devices.
- **Also Away From Home** lets them find each other anywhere, with the help of Syncthing's public servers. Those may pass your files on, but can't read them. Turn it on for each device.
- One plays while the other sleeps? The save goes over the next time both are on. **When It Runs: Always** on one device helps, and so does a computer or phone with Syncthing.
- When two devices changed the same file, the newer one is used and the other stays beside it, with `sync-conflict` in its name.
- What was replaced or deleted is kept for 14 days in `.stversions` in that folder.
- Nothing shows up? Some Wi-Fi, like a hotel's or a guest network, keeps devices apart. Use **Syncthing** and type the ID, or Google Drive.
- Inside, it's FITA's own Syncthing. The **Syncthing** page shows the same folders and devices with every setting.

### Syncthing

It's the real [Syncthing](https://syncthing.net), so it works with the one on a computer or phone. FITA adds nothing by itself: you choose the folders and the devices. **Sync Saves > Syncthing > Turn It On**, and allow FITA to reach your files.

- **Add Device** lists the devices on the same Wi-Fi that have Syncthing on, by the start of their ID. Or type the ID. Then say yes on the other device. **Show This Device's ID** has a picture a phone can read.
- **Add Folder**: choose any folder, its name, ID, type (send and receive, send only, receive only), what happens to old versions, and who it's shared with. The other device is asked to add it, and chooses where it goes there.
- Choose a folder or a device to share, pause, rename or remove it.
- **Open Syncthing's Own Page** has everything else, as on a computer: ignore patterns, addresses, limits. Touch works best there. **L1** and **R1** scroll, **B** closes it.
- **Games Wait for It**, on a folder's page: before a game, FITA waits a moment for the newest files, and sends yours after. It's on by itself only for folders that look like saves.
- It runs while FITA or a game is open, and for ten minutes after. **When It Runs** makes it run always.
- Don't sync the same folder with FITA and a Syncthing app on one device.
- It needs a 64-bit device. Android keeps `Android/data` closed, so an emulator has to save somewhere else.

If two devices changed the same save, the newer one is used and the other stays beside it, with `sync-conflict` in its name.

## RomM

[RomM](https://romm.app) keeps your games on your own server. **Settings > Accounts > RomM.**

1. Type your server's address, like `192.168.1.20:8080` or `romm.example.com`.
2. FITA shows a QR code and a short code. Scan the QR code with a phone that's signed in to RomM, or open the link under it on a computer. Check that RomM shows the same code and approve it. You never type your password in FITA.

Then **Menu > RomM Games** shows your library. Press **A** to download a game to your ROM folder, the first one if you have more, and your shelf.

This needs RomM 5.0 or newer. On 4.8 and 4.9, RomM shows the code and you type it in FITA. Outside your home network the address must start with `https`.

## Your other apps

The last page beside the shelf, **Apps**, has every app on your device: press **L1** on the consoles, or choose **Menu > Apps**. **A** opens one. **X** pins it to the top, or opens Android's page about it, where you can uninstall it.

**Settings > FITA as Home Screen** makes FITA what the Home button brings you to, and what you see when the device starts. Android shows its list of home apps, and you choose FITA there. Change it back in the same place.

## Get Apps

Emulators, frontends and tools for handhelds, from the [Obtainium Emulation Pack](https://github.com/RJNY/Obtainium-Emulation-Pack) by RJNY and others. FITA downloads each app from its own makers, checks for updates, and Android asks you before anything is installed. **Select** adds an app of your own by its address.

![Get Apps](pictures/apps.jpg)

## Quick Settings

Press **L3**: brightness, volume, Wi-Fi, Bluetooth, quiet mode, battery and your notifications, without leaving the shelf.

![Quick Settings](pictures/quick.jpg)

## Look and Sound

**Settings > Look and Sound.** The shelf changes as you choose.

- **Theme:** the whole room at once. **Bedroom**, **90s Arcade**, **Beach House** in Rio, **Space Station**, **Video Store** or **Winter Cabin**. Each theme keeps its own shelf, color and poster.
- **Time of Day:** morning, day, sunset, night, a rainy evening, or **Follow the Clock**. In the cabin it snows instead, and from the station you see a meteor shower.
- **Poster** by the window: one of your games' boxes, a picture of your own, or one of FITA's posters.
- **Flag** on the board: choose from 248, of countries and regions. Cappy's headband takes its colors, in the room and on her name board.
- **Shelf:** walnut, oak, cherry, ebony or white.
- **Color** of the menus, **Sounds** on or off, and **your own picture** behind the shelf. It becomes the theme **My Picture**.

| | |
|---|---|
| ![Morning](pictures/room-morning.jpg) | ![Day](pictures/room-day.jpg) |
| ![Night](pictures/room-night.jpg) | ![A rainy evening](pictures/room-rain.jpg) |

**The screen saver** shows the games of your whole library over the whole screen, one after the other, in no order. Start it with **X** on the consoles or in the menu, or have it start by itself with **Settings > Screen Saver**, after 1 to 20 minutes without a press. **A** goes to the game you see, any other button closes it. If your device turns its screen off sooner than that, Android's own screen timeout comes first. After half an hour FITA lets the screen turn off.

**Graphics** is how much FITA draws. **Auto** finds out by itself: a small device starts with **Light** (no reflections, floating dust, falling rain or fine grain), and one that still can't keep up goes to **Lightest**, which also draws fewer pixels. Choose **Full**, **Light** or **Lightest** to decide yourself. Once things have moved for a while, the line below shows how many frames a second there are.

## Cappy

Cappy the capybara lives on your shelf. Tap her for a cuddle. Hold her for a moment, or press **R3**, to visit her room.

- **Feed her.** Watermelon is always free.
- **Play** ball, football or a video game with her, or **Catch Treats** with the D-pad or a finger.
- **Bathe her, let her sleep, cuddle her.**
- Playing your games earns coins: one for every five minutes. Caring for her raises her level and unlocks new things to do.

She never gets sick or sad, and she never costs real money. After a long time away she's just a little hungry, and happy to see you.

![Cappy's room](pictures/cappy.jpg)

**Dress Up:** buy her a party hat, headphones, a wizard's hat or a crown and cape with her coins. Choose one to see it on her, and press again to buy it. She wears it in her room and on the second screen while you play. The gold medal can't be bought: beat a [game of the month](#games-of-the-month) to win it.

### Cappy's Name Board

**START > Stamp Cappy's Board.** The first time you type your name. Then Cappy is stamped on your screen, holding a board with your name and today's date. She stays there over games and other apps.

- **One finger** moves her, **two** make her larger or smaller.
- Drop her on the **✕** at the bottom when you're done, or choose **Put Cappy's Board Away** in the menu.
- Change the name in **Settings > Name on Cappy's Board**.
- To call her in the middle of a game, add **Cappy's Board** to Android's quick settings: swipe down from the top, press the pencil and drag it in. The same button puts her away.

Android asks once to let FITA display over other apps.

## GammaOS Nano

On a handheld with GammaOS Nano, FITA can take the place of Nano's home and play with Nano's own emulators. It needs no root. This leans on how GammaOS works today, so an update of GammaOS can break it.

1. In Nano, open FITA's Options and turn on **Keep Running in Background**. With two screens, turn on **Run on Primary Screen** too.
2. In FITA, turn on **Settings > Start the Device in FITA**. It asks for two permissions: to see notifications, which is how Nano wakes it, and to display over other apps.
3. Start the device again. Nano's home shows first, and FITA follows a few seconds after Android is up.

**melonDS (Nano)** and **Azahar (Nano)** come first for DS and 3DS. Nano's RetroArch is in the list of emulators too, at the end: it uses both screens itself, so the guide can't be beside it. **DraStic (Nano)** shows after you played one game with it from Nano's home.

Settings > **Go to Nano's Home** brings you back there. **After a Nano Game** chooses what comes when you quit one of Nano's emulators.

## Fill the black bars

A Game Boy Advance game doesn't fill a wide screen. FITA can fill the rest with the game's own edges, mirrored and softened, behind a thin dark line. It works in FITA's built-in emulators and in RetroArch's own app: handhelds, 8 and 16-bit consoles, and PlayStation.

1. Close RetroArch. In FITA, press **Start**, open **Fill the Black Bars** and turn it on.
2. If you have RetroArch's app, choose its folder. It's called **RetroArch**, in the device's own storage. The built-in emulators use the same one, so both get it. Without the app there is nothing to choose: Android only has to allow FITA to reach your files.
3. Start a game.

**Reflection** and **Dark Line** change how it looks, from the next game you start. **Game Position** moves the game to the top or the bottom of the screen, with the whole reflection on the other side. It matters on squarer screens, where the bars are above and below. **Integer Scale** draws every pixel of the game equally large. The game gets a little smaller, and the reflection fills the rest.

**Screen Looks** makes games look like the screen they were made for. Choose one for all handhelds, one for all TV consoles, or one for each system:

| Look | What it does |
|---|---|
| **Grid** | Thin lines between the pixels |
| **Dots** | Round pixels, like an old handheld |
| **LCD** | Red, green and blue stripes in every pixel |
| **Scanlines** | Dark lines across the picture |
| **CRT** | An old television: scanlines, a softer picture and colored glass |

Only the game gets the look. The reflection stays clean. **Strength** goes from Soft to Strong. Start the game from FITA, so that each system gets its own look.

Want more? At the end of the list, **RetroArch Shaders** has the shaders RetroArch itself comes with, sorted by kind. FITA takes the one you choose from RetroArch, or downloads it if your RetroArch doesn't have it, and puts it before its own, so it's drawn on the game and not on the reflection. FITA starts those games with RetroArch's **vulkan** video driver. If a game stays black, change **Video Driver** in the same menu. Some shaders are too heavy for a small handheld. Shaders that draw a border of their own aren't in the list.

You can combine them. Once a system has a shader, **RetroArch Shaders** shows its list: **Add a Shader on Top**, or open one to move it, change it or take it out. The first is drawn first, so put colors before dots or lines, like *gba color* and then *lcd grid v2*. **FITA's Look on Top** adds one of the simple looks after them. Not every pair works together: if the game fills the whole screen and the reflection is gone, take one out.

**Fine-Tune**, on a system's page, has the same sliders as beside a game: **Color**, **Shadows** and **Warmth**, and everything its shader can change. Left and right move one, **X** puts them all back. You'll see it the next time you start a game.

A shader you saved for one game or folder in RetroArch still comes first.

The RetroArch from Google Play can't see the files FITA makes. The one in Get Apps can.

Turn it off and RetroArch is as it was: FITA kept a copy of the settings it changed.

## When something doesn't work

| What you see | Try this |
|---|---|
| No games found | Choose the folder **above** your system folders. Check the names in [the table](#folders-fita-knows). |
| RetroArch opens and closes again | Download that core inside RetroArch, or choose another one with **Select**. |
| An emulator opens without the game | Open it once by itself and finish its own setup, then try again. |
| "Can't reach this folder" | RetroArch needs games on the device or its card, not in a cloud folder. |
| Get Missing Covers finds nothing | Give your files full names, like `Game Title (USA).gba`. |
| Games are grey | Their card or folder isn't there now. Put the card back, or remove the folder in **ROM Folders**. |
| A RomM game doesn't download | Choose your ROM folder again when FITA asks, so it may write there. |
| The second screen stays dark | **Settings > Second Screen** off and on again. |

FITA looks for a new version each time it starts, and Cappy holds up a sign when there is one. **Settings > Check for a New FITA** looks at once.

Still stuck? [Open an issue](https://github.com/Dmussi/FITA/issues) with a photo and the version from **Settings > Check for a New FITA**.

## What FITA sends, and where

The whole [privacy policy](https://fita.mussi.app/privacy.html) is on FITA's site. In short:

FITA has no account of its own, no ads and no tracking. Your library, play time and Cappy stay on your device. It goes online only for these, and only when you use them:

- **GitHub**, to look for a new FITA, the list for Get Apps, the games of the month and RetroArch's shaders, and the makers' own pages for the apps you install.
- **The libretro project**, for covers and the built-in emulators.
- **LaunchBox**, for covers, backs and spines. The lists FITA looks them up in are on GitHub.
- **ScreenScraper** and its community, for artwork and descriptions.
- **RetroAchievements** and your **RomM** server, if you connect them.
- **Google Drive**, if you sign in. The folders you choose go straight to your own Drive.
- **Your other devices**, if you turn on Syncthing. Syncthing's own servers help them find each other, and pass your saves on, locked, when they can't meet directly. FITA has turned off its usage and crash reports.
- **The websites you open** to find a guide.
