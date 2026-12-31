<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="Assets/Logos/dmc_tv_os_on_dark.png">
  <img src="Assets/Logos/dmc_tv_os_on_light.png" alt="DMC TV OS" width="360">
</picture>

# DMC TV OS

**Streaming · Gaming · Entertainment for Nintendo Switch**

[Download](https://github.com/DMC-Systems/DMC-TV-OS/releases/tag/v1.4) · [Installation](SD-Karte/ANLEITUNG.md) · [Features](#interface) · [Screenshots](Documentation/GALLERY.md) · [Changelog](Documentation/CHANGELOG.md)

| Version | Platform | Base |
| :---: | :---: | :---: |
| 1.4 | Nintendo Switch V1 (HAC-001) | LineageOS 22.2 / Android 15 |

</div>

DMC TV OS turns an **unpatched Nintendo Switch V1** into a streaming and gaming device for your TV. It combines a custom TV interface and apps built on [LineageOS 22.2 for nx_tab](https://wiki.lineageos.org/devices/nx_tab/) (Android 15), booting from the SD card through [Hekate](https://github.com/CTCaer/hekate). The system runs entirely from the SD card, leaving the Switch's internal storage untouched when following the installation guide.

![DMC TV OS home screen](Documentation/Screenshots/01-home.png)

[Explore the full screenshot gallery](Documentation/GALLERY.md)

## Installation

1. Download and extract [DMC-TV-OS-1.4.zip](https://github.com/DMC-Systems/DMC-TV-OS/releases/download/v1.4/DMC-TV-OS-1.4.zip).
2. Follow the [installation guide](SD-Karte/ANLEITUNG.md) to prepare the SD card, partition it in Hekate and install the system over USB.

There is no ISO. The included script downloads Hekate, LineageOS and Google Apps directly from their official sources and checks their checksums. **Back up your SD card before installation.**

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
| Installation | [SD card setup](SD-Karte/ANLEITUNG.md) |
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
