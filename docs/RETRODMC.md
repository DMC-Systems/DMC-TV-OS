# RetroDMC 0.2

The RetroPie-inspired gaming hub for DMC TV OS brings Android games and retro consoles together. Launch it from the app overview.

## Getting started

1. Open RetroDMC, then enable network sharing via Plus → Netzwerkfreigabe → Freigabe.
2. Enter the displayed path in Windows Explorer, for example \\192.168.178.50\RetroDMC. The Switch displays the username and password.
3. Copy ROMs into ROMs and the corresponding console folder. Games appear automatically, followed by cover art and descriptions.

If Explorer does not work, open http://ADDRESS:8085 in a browser and use the same credentials. Free games are available under Plus → Homebrew Store.

## Controls

| Button | Action |
| --- | --- |
| A, B | Open, back |
| X | Game options; random game in main menu |
| Y | Favorite; search in main menu |
| L, R | Next initial letter |
| Minus | Search and filters |
| Plus | Menu |
| **L + R + Minus** | In-game emulator menu |

Change shortcuts under Settings → Controller. L3, R3 (GameMapper) and ZL + L + R3 (reserved) are not assigned. Without a controller, three fingers on the screen or Esc opens the game menu.

- **DS / 3DS in dock:** right stick moves the cursor; R3 taps.
- **Multiplayer:** first controller input becomes player 1. Swap seats from the game menu under Controller and buttons.
- **Android games:** use X → Open Key Mapper. To return to RetroDMC, hold L3 + R3 for two seconds → Switch to RetroDMC.

## Consoles

| Console | Emulator | License | Android emulator test |
| --- | --- | --- | --- |
| NES | FCEUmm | GPLv2 | Video, controls, save, resume |
| SNES | Snes9x | Non-commercial | Video |
| N64 | Mupen64Plus-Next | GPLv2 | Video |
| Game Boy | Gambatte | GPLv2 | Video |
| Game Boy Color | Gambatte | GPLv2 | Untested |
| GBA | mGBA | MPL 2.0 | Video |
| DS | melonDS DS | GPLv3 | Video |
| PlayStation | PCSX-ReARMed | GPLv2 | Video |
| PSP | PPSSPP | GPLv2 | Video |
| Mega Drive | Genesis Plus GX | Non-commercial | Starts; video not verified |
| Master System | Genesis Plus GX | Non-commercial | Untested |
| Dreamcast | Flycast | GPLv2 | Untested |
| Arcade | FBNeo | Non-commercial | Untested |
| GameCube, Wii (experimental) | Dolphin | GPLv2 | Video |
| Wii U (experimental) | Cemu | MPL 2.0 | Video for two free programs |
| 3DS (experimental) | Citra | GPLv2 | Requires OpenGL ES 3.2; hardware testing pending |
| PS2 (experimental) | Play! | MIT | Requires OpenGL ES 3.2; hardware testing pending |

Cores are unmodified builds from buildbot.libretro.com, with source at github.com/libretro. Non-commercial means redistribution without sale, subject to the applicable licenses. **No emulator has yet been tested on physical Switch hardware.** Expect low frame rates for PS2, GameCube, Wii, Wii U and 3DS.

BIOS files are optional; recommended files are listed under Settings → Emulators → Console. Put them into RetroDMC/BIOS. Extract ROMs from 7z and RAR archives first; ZIP works directly for cartridge consoles. Arcade games must match the FBNeo version.

## Wii U

- Place .wua, .rpx, title.tmd with its folder, .wud or .wux files under ROMs/WiiU.
- Encrypted images require your own keys in BIOS/Cemu/keys.txt. No keys are included.
- Minus + L3 switches between TV and GamePad displays. The right stick acts as a stick; use the touchscreen to interact with GamePad.
- No save states; save within the game.
- First launch may stutter due to shader compilation.
- Image filters are unavailable, but aspect ratio and volume are adjustable.

## Save data

- Normal saves are in Saves/<Console>, and save states in Saves/States.
- Eight slots per game with preview image, plus an automatic slot on exit. On next launch, RetroDMC asks whether to resume.
- Modified saves are backed up to Backups before each launch; ten versions are retained.
- Save states may become incompatible after emulator updates. Keep important progress in normal in-game saves.

## Custom themes

Place a directory or ZIP with theme.json in RetroDMC/Themes. Templates are in Source/RetroDMC/src/main/assets/themes. Optional logos/<code>.png, backgrounds/<code>.jpg and fonts. Console codes: nes, snes, n64, gb, gbc, gba, nds, 3ds, gc, wii, ps1, ps2, psp, wiiu, ms, md, dc, arcade.

| Field | Values |
| --- | --- |
| carousel | strip, wheel, column |
| list | detail, grid |
| animation | slide, zoom, fade |
| backdrop | art, grid, waves, dots, plain |

## Technical details

- Android app with a custom libretro runtime (Source/RetroDMC/src/main/jni/retro.cpp). Each game runs in its own process; a crash only closes that game.
- SMB 2.1 server with NTLMv2 and mandatory signing, one share and user, private addresses only. Signed but not encrypted. Windows uses port 445; dmc_retro.rc redirects it to 4450.
- Game data: libretro-database (CC BY-SA 4.0). Art: libretro-thumbnails on GitHub. Descriptions: Wikipedia (CC BY-SA 4.0). Only game and console names are transmitted; disable under Settings → General.
- Homebrew Store: 69 openly licensed games from Homebrew Hub, files checked with SHA-256. Regenerate using python Scripts/build_store.py.
- Build: BUILD_RETRODMC.bat. Tests: Tests/retro. For Android emulator builds use Gradle with -PretroAbi=x86_64.

## Not yet included

PC Remote Play, PS4 Remote Play, RetroAchievements and online netplay are not implemented. Performance statistics show FPS, game CPU, RAM, battery and power consumption as exposed by Android. GPU metrics are omitted because reading them may have caused the December 24 freeze. The in-game menu applies to emulated games only; Android games use GameMapper.
