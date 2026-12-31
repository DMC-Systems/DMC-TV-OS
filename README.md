<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="Assets/Logos/dmc_tv_os_on_dark.png">
  <img src="Assets/Logos/dmc_tv_os_on_light.png" alt="DMC TV OS" width="360">
</picture>

# DMC TV OS

**Streaming · Gaming · Entertainment for Nintendo Switch**

[Download](https://github.com/DMC-Systems/DMC-TV-OS/releases/tag/v1.4) · [Installation](#installation) · [Features](#interface) · [Screenshots](Documentation/GALLERY.md) · [Changelog](Documentation/CHANGELOG.md)

| Version | Platform | Base |
| :---: | :---: | :---: |
| 1.4 | Nintendo Switch V1 (HAC-001) | LineageOS 22.2 / Android 15 |

</div>

DMC TV OS turns an **unpatched Nintendo Switch V1** into a streaming and gaming device for your TV. It combines a custom TV interface and apps built on [LineageOS 22.2 for nx_tab](https://wiki.lineageos.org/devices/nx_tab/) (Android 15), booting from the SD card through [Hekate](https://github.com/CTCaer/hekate). The system runs entirely from the SD card, leaving the Switch's internal storage untouched when following the installation guide.

![DMC TV OS home screen](Documentation/Screenshots/01-home.png)

[Explore the full screenshot gallery](Documentation/GALLERY.md)

## Installation

Unlike a PC ISO, DMC TV OS is not flashed as a single image. First prepare the boot files, partition the card using Hekate on the Switch, and then install the system over USB from a PC.

**The SD card will be erased. Back it up first.** Do not select any eMMC options in Hekate; this keeps internal storage untouched. Proceed at your own risk.

### Requirements

- **Unpatched, RCM-capable Nintendo Switch V1.** Check your serial with [Switch Serial Checker](https://suchmememanyskill.github.io/guides/switchserials/). Other models have not been tested.
- RCM loader, or an RCM jig and PC
- Fast microSD card, preferably 64 GB or more
- USB-A to USB-C **data cable** (USB-C to USB-C did not work in our setup)
- Windows 10 or 11 with 4 GB of free storage
- Attached Joy-Cons previously paired in the original Switch system, and at least 50% battery

### 1. Prepare files on your PC

1. Download [DMC-TV-OS-1.4.zip](https://github.com/DMC-Systems/DMC-TV-OS/releases/download/v1.4/DMC-TV-OS-1.4.zip) and extract it completely.
2. Run SD_KARTE_VORBEREITEN.bat. It downloads roughly 1.5 GB from the official sources (Hekate, LineageOS 22.2, Google Apps), checks hashes and creates the SD-Karte-Inhalt, RCM-Payload and Pakete directories. It does not format anything. If the LineageOS download is interrupted, rerun the script to resume.
   - To skip Google Apps and Play Store, run in PowerShell: `.\SD_KARTE_VORBEREITEN.bat -OhneGoogle`.
3. Download [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and extract them so platform-tools\adb.exe is next to INSTALLIEREN.bat.

### 2. Copy files to the SD card

1. Format the card as **FAT32**, not exFAT. **Double-check the drive letter.** Cards up to 32 GB can be formatted in File Explorer. For larger cards, open an administrator terminal and replace F with your card's drive letter:

   ```powershell
   cmd /c "format F: /FS:FAT32 /A:32K /Q"
   ```

   Recent Windows 11 versions support this. If Windows reports the card is too large, use a FAT32 tool such as [Rufus](https://rufus.ie) (non-bootable, FAT32).
2. Copy the **contents** of SD-Karte-Inhalt to the card root. It should contain bootloader, switchroot, DMC and payload.bin.
3. Safely eject the card.
4. Copy RCM-Payload\payload.bin onto the RCM loader if it does not already start Hekate 6.1.0 or later.

### 3. Partition the card in Hekate

1. Power off the Switch, insert the card, enter RCM and launch the payload.
2. Select **Tools → Partition SD Card**. Hekate backs up and restores the copied files.
3. Allocate Android space (about 48 GB on a 64 GB card, at least 16 GB); set emuMMC and Linux to zero. The remainder stays FAT32.
4. Select **Next Step → Start**, wait and confirm with Power. Choose **Dynamic: Android 13+** when asked.
5. Select **Flash Android**. Decline rebooting into recovery by choosing **No**.
6. In the main menu choose **Nyx Settings → Dump Joy-Con BT**. Both Joy-Cons should be found.

### 4. Install the system

1. Open **More Configs**, hold Volume Up and tap **DMC TV OS**. Release when the logo appears. LineageOS recovery starts. If touch does not respond, navigate with volume buttons and confirm with Power.
2. Select **Factory reset → Format data / factory reset** and confirm.
3. Connect the Switch over USB and run INSTALLIEREN.bat on the PC.
4. Before each package, select **Apply update → Apply from ADB** on the Switch. Order: LineageOS, Google Apps, DMC TV OS. Recovery may report “Signature verification failed” for add-ons. Review the package provenance and verification status before continuing with trusted packages.
5. After **all** packages are installed, select **Reboot system now**.

### 5. First launch

1. The first boot may take up to 15 minutes. Complete Android setup (language, Wi-Fi, account).
2. DMC TV OS appears. Press A, B, X and Y in sequence to learn the Nintendo button layout.
3. Set up the controller keyboard under Settings (Einstellungen) → Controller → Controller-Tastatur.
4. Enable smartphone remote control (Smartphone-Fernbedienung) under Settings if desired.
5. Install available streaming apps from the Play Store under Apps.

After a complete shutdown, Switch V1 requires the RCM loader again. Use standby for daily operation. To launch DMC TV OS automatically after three seconds in Hekate, replace bootloader\hekate_ipl.ini on the card with DMC\hekate_ipl_autostart.ini (rename it).

### Troubleshooting

| Problem | Solution |
| --- | --- |
| Black screen after RCM loader | Insert card fully and resend the payload |
| DMC TV OS missing in Hekate | Check More Configs; bootloader/ini/android.ini must be on the card |
| PC cannot find the Switch | Try USB-A to USB-C directly on the Switch, not the dock; select the [Google USB driver](https://developer.android.com/studio/run/win-usb) for Android in Device Manager |
| Transfer stops at 47% | Normal if recovery reports success |
| “LineageOS ist noch nicht installiert” | Follow package order |
| “Benoetigt Android 15 (SDK 35)” | Wrong LineageOS version; DMC TV OS 1.4 requires 22.2 |
| No Play Store | Google Apps must be installed before first boot; repeat step 4 |

### Uninstall

DMC TV OS is stored only on the SD card. To remove it, back up the card, then prepare it again as a normal FAT32 card (this erases it) and copy your own files back. The internal storage of the Switch needs no changes.

### Manual setup

For Linux, macOS or if the script fails:

1. Download [Hekate 6.5.6](https://github.com/CTCaer/hekate/releases/tag/v6.5.6). Copy bootloader to the SD card and use hekate_ctcaer_6.5.6.bin as payload.bin for the loader.
2. Download [LineageOS 22.2 for nx_tab](https://download.lineageos.org/devices/nx_tab/builds). Place boot.img, recovery.img and nx-plat.dtimg in switchroot/install/; place bl31.bin, bl33.bin and boot.scr in switchroot/android/.
3. From Dateien, copy android.ini to bootloader/ini/, hekate_ipl.ini to bootloader/, and both BMP files to switchroot/android/.
4. Download [MindTheGapps 15 arm64](https://github.com/MindTheGapps/15.0.0-arm64/releases).
5. Instead of INSTALLIEREN.bat in step 4, use adb sideload FILE.zip for each package: LineageOS, MindTheGapps, Dateien/DMC-TV-OS-Addon.zip.

Based on the [official LineageOS installation guide](https://wiki.lineageos.org/devices/nx_tab/install/variant1/). File names remain as supplied in v1.4.

## Interface

| Profile selection | App library |
| :---: | :---: |
| [![Profile selection](Documentation/Screenshots/02-profiles.png)](Documentation/Screenshots/02-profiles.png) | [![App library](Documentation/Screenshots/03-app-library.png)](Documentation/Screenshots/03-app-library.png) |

- Home screen with large tiles, favorites, recently used apps and search
- “Who's watching?” profile selection for up to six users, each with individual favorites and appearance; installed apps and accounts are shared
- Customizable wallpaper, accent color and tile size
- Media library for local and USB movies, series and music
- Built-in network, Bluetooth, display, sound, controller and application settings
- Power menu with standby, restart and shutdown
- Controller-friendly on-screen keyboard for all apps
- Custom logo and boot animation

Streaming apps such as Netflix, Disney+, Prime Video, YouTube, Twitch, Crunchyroll and Spotify can be installed from the Google Play Store when available. Playback and resolution depend on each service.

## DMC Stream

![DMC Stream category selection](Documentation/Screenshots/04-dmc-stream.png)

<img src="Assets/AppIcons/dmcstream.png" alt="DMC Stream" width="72" align="right">

A dedicated TV-friendly browser for movies, series and anime. Three large tiles open your preferred websites. ARD, ZDF and Crunchyroll are configured by default; every address can be changed. DMC Stream does not supply films or series.

- Full-screen video
- Ad and tracker filtering with counter
- Pop-up blocking
- History and session restore
- Cookie and website data management
- Controller and touchscreen navigation
- Automatic page reload when connectivity returns

## DMC GameMapper

![GameMapper settings](Documentation/Screenshots/06-gamemapper.png)

Play touch-based Android games using a controller. Map buttons and sticks to simultaneous touch inputs.

- Transparent in-game editor, controlled by touch or controller
- Buttons, analog sticks, D-pad, triggers, swipe gestures and camera controls
- Adjustable position, size, sensitivity and dead zones
- Automatically loaded per-game profiles
- Profile import and export
- Controller testing and stick calibration

| Shortcut | Action |
| --- | --- |
| 3× R3 | Open or close editor |
| 3× L3 | Toggle mapping |
| Hold L3 + R3 for two seconds | Switch profile |

Some games permit touch input only under their rules. Check before using the mapper to avoid account restrictions.

[GameMapper guide](Documentation/DMC_GAMEMAPPER.md)

## RetroDMC

![RetroDMC preview](Documentation/retrodmc_vorschau.jpg)

A RetroPie-inspired gaming hub combining Android games and classic consoles in a controller-friendly interface.

| Console support | Experimental, usually lower frame rates |
| --- | --- |
| NES, SNES, Nintendo 64, Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, PlayStation, PSP, Master System, Mega Drive, Dreamcast and Arcade | GameCube, Wii, Wii U, Nintendo 3DS and PlayStation 2 |

- Automatic cover art and descriptions
- Eight save-state slots per game with previews, plus automatic saving on exit (Wii U uses in-game saves only)
- In-game menu with L + R + Minus
- Homebrew Store with 69 free games
- Game transfers from a PC via Windows Explorer or browser
- Five themes and support for custom themes
- Favorites, search and play statistics
- Direct access to GameMapper for Android games

Games and BIOS files are not included. RetroDMC is supplied as source code and must be built separately.

[RetroDMC guide](Documentation/RETRODMC.md)

## DMC Remote

<img src="Assets/AppIcons/dmcremote.png" alt="DMC Remote" width="72" align="right">

Turn your smartphone into a remote control without a cloud service or account. Scan the QR code on the TV to pair.

- iPhone browser support and dedicated Android app
- D-pad, touchpad and keyboard
- Launch installed apps directly
- Standby, wake and shutdown
- Local network access for paired devices only

[DMC Remote guide](Documentation/DMC_REMOTE.md)

## Controller compatibility

Tested with Joy-Cons on the Switch. Pro Controllers and other Bluetooth or USB controllers are intended to work but have not yet been tested.

## Development status

Version 1.0 was installed through recovery on a Switch V1 (HAC-001), then updated to 1.4. The release package is a fresh assembly of those apps. It has been checked on a PC, but a fresh installation on the Switch has not yet been tested. Please report issues through GitHub.

Emulators have been tested primarily in the Android emulator on PC. Master System, Game Boy Color, Dreamcast and Arcade have not yet been tested. No emulator has been verified on physical Switch hardware.

Known limitations:

- Widevine L3 DRM may limit streaming resolution. See [streaming compatibility](Documentation/STREAMING_COMPATIBILITY.md).
- A full shutdown requires the RCM loader again; standby is suitable for daily use.
- LineageOS system updates remove the add-on. Reinstall `DMC-TV-OS-Addon.zip` through recovery afterward.
- The GameMapper touch service runs in the SELinux `su` domain because LineageOS does not provide a dedicated domain.
- The current app interface and the original installation archive use German labels.

## More screenshots

| Media library | Quick menu |
| :---: | :---: |
| [![Media library](Documentation/Screenshots/05-media-library.png)](Documentation/Screenshots/05-media-library.png) | [![Quick menu](Documentation/Screenshots/07-quick-menu.png)](Documentation/Screenshots/07-quick-menu.png) |

[View all screenshots at full size](Documentation/GALLERY.md).

## Documentation

| Area | Guide |
| --- | --- |
| Installation | [SD card setup](#installation) |
| Profiles | [User profiles](Documentation/PROFILE.md) |
| Remote control | [DMC Remote](Documentation/DMC_REMOTE.md) |
| Gaming | [GameMapper](Documentation/DMC_GAMEMAPPER.md) · [RetroDMC](Documentation/RETRODMC.md) |
| Updates | [Wi-Fi updates](Documentation/WLAN_UPDATE.md) |
| Streaming | [Compatibility](Documentation/STREAMING_COMPATIBILITY.md) |
| Development | [Build guide](Documentation/BUILD_GUIDE.md) |
| Support | [Troubleshooting](Documentation/TROUBLESHOOTING.md) |

## Building from source

See the [build guide](Documentation/BUILD_GUIDE.md).

## Disclaimer

DMC TV OS is an independent hobby project and is not affiliated with Nintendo, Google, LineageOS, Switchroot or any streaming provider. All trademarks belong to their respective owners. DMC TV OS contains no commercial games or keys and does not circumvent streaming DRM. See [third-party components](THIRD_PARTY.md). Use at your own risk.
