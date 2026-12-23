# FITA, rebuilt

FITA is a new app, not a fork. It takes over from D-Slot, which came from
[slot. for Android](https://github.com/Baggio94/slot-for-android). D-Slot stays
as it is, with bug fixes only, until FITA can replace it.

## The idea

A shelf of real boxes. Pick one, it opens the way that box opened, the
cartridge or disc comes out and goes into the slot. In Brazil a game cartridge
is a *fita*.

## The rule: our own code

- What someone else wrote is inspiration, never a source. That goes for slot.
  for Android, for other contributors' parts of D-Slot, and for any other
  frontend: look at what a feature does for the player, then design and write
  FITA's own. No copied code, art, shaders or sounds, and no line-by-line
  rewording either.
- Only what Diego and Claude wrote for D-Slot can move here. Lines in those
  files by anyone else (slot., Billy Cropley, Codex) are written again on the
  way.
- `tools/origin/check.py` compares FITA with everyone else's lines in D-Slot.
  It is run at the end of each step.
- Facts aren't code: an emulator's package name or a file format is the same
  for everyone.
- One exception, Diego's choice on 23 December 2026: slot.'s cartridge pictures,
  under their GPL-3.0 licence and with credit, in `art/carts/slot` only. They
  can be replaced one by one with FITA's own. This is for art, not code.
- No console makers' names or logos drawn into our art, and no product photos,
  except the consoles on the system select, which today's FITA already has.
- Third-party libraries and data are listed in the README with their licences.

What D-Slot is made of, by `git blame` on 23 December 2026 (tests left out):

| Part | From slot. | Written for D-Slot |
|---|---|---|
| Rust (shelf, drawing, menus, storage) | 44,164 | 8,899 |
| Kotlin (Android) | 18,432 | 13,183 |

## How it is built

- `core`: plain Kotlin, no Android. The systems, the 3D models, the shelf's
  movement, the shaders. Tested on any computer.
- `app`: Android. Draws the shelf with OpenGL ES 3, reads folders, starts
  emulators, draws the menus.
- `tools/preview`: draws the shelf on a computer with the same models and
  shaders, to look at a change without a device.

## Steps

1. **Shelf** (this one): boxes for 23 systems, opening, the slot, folders,
   ES-DE artwork, starting RetroArch and standalone emulators.
2. **Second screen and guides**: art, info and guides beside the shelf.
3. **Get Apps and Quick Settings**, and FITA updating itself.
4. **Collections, stats, achievements**, search and artwork download.
5. **RomM and Syncthing saves** (built: Romm.kt, RommHome.kt, RommWindow.kt, Saves.kt). The largest: D-Slot's RomM and save code is
   nearly all slot.'s, so it is written again.
6. **Cappy to look after** (built: Pet.kt, PetWindow.kt, tools/capy/pet.py), Diego's idea of 23 December 2026: feed her, play
   with her, let her sleep, watch her grow as you play. She is never lost or
   ill for being left alone. Her sheets are in `art/capy` (`pack.png`,
   `stickers.png`, `assets.png`). No other company's name, mushrooms or
   question blocks.
7. **Setup, themes, polish** (built: SetupWindow.kt, Look.kt, Looks.kt, tools/rooms, tools/sounds), then 1.0 takes the place of today's FITA.

| D-Slot feature | Source | For FITA |
|---|---|---|
| Emulator launching, second screen, Get Apps, Quick Settings, setup wizard | Ours | Move, then fit to the new look |
| Guides, collections, stats, RetroAchievements, screenshots, ES-DE media | Ours | Move |
| Shelf, menus, animations, cartridge art, wallpapers, sounds | slot. | New |
| RomM, save folder, folder sync, label matching | slot. | New |
