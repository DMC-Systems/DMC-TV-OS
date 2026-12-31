# Changelog

## RetroDMC 0.2 (2026-12-25)

- Experimental Wii U support (Cemu), with Vulkan output in the emulator runtime
- Render target and returned frame for Vulkan cores; OpenGL cores unchanged

## 1.4 (2026-12-25)

- **RetroDMC 0.1:** Gaming hub with Android games, 17 consoles, network sharing, Homebrew Store, themes and statistics; see [RetroDMC](docs/RETRODMC.md).
- Launcher: RetroDMC in the app overview; learned button mappings apply there too.
- GameMapper can be opened from RetroDMC and returns to it. It disables Joy-Con mouse mode within RetroDMC.
- Wi-Fi updates transfer large apps in chunks and configure RetroDMC permissions.
- The original 1.4 system add-on included RetroDMC; the GitHub release provides RetroDMC as source code.

## 1.3 (2026-12-24)

- **Profiles:** “Who's watching?” on startup, with up to six users and individual favorites and appearance; see [Profiles](docs/PROFILES.md).
- Help removing the Android PIN prompt; swipe lock screen is skipped.
- **Wi-Fi updates** from a PC, with one-time USB setup.

## 1.2.2 (2026-12-24)

- GameMapper disables Joy-Con mouse mode during mapping and editing so the right stick and ZR reach the game.

## 1.2.1 (2026-12-24)

- Joy-Con mouse clicks no longer interrupt active touches.
- Touchscreen position is saved per resolution for faster activation.

## 1.2 (2026-12-24)

- **DMC GameMapper:** controller support for touch games, including multi-touch, transparent editor and profiles.
- New Settings → Gaming section with profiles, controller testing, calibration, shortcuts, import, export and diagnostics.
- New `dmc_touchd` touch service in the system add-on.
- DMC Remote supports the mapping editor.
- The DMC system service processes controller input and detects the foreground app without reading screen content.
- Long settings lists no longer overflow the header.

## 1.1 (2026-12-24)

- **DMC Remote:** smartphone web remote hosted directly by DMC TV OS, plus an Android app.
- New smartphone remote settings with QR code, pairing code and device list.
- Power Menu service expanded to handle remote buttons, pointer and text input.
- DMC Stream: remote playback, pause and seeking; pointer accelerates during rapid taps.
- Home button closes open launcher menus.

## 1.0 (2026-12-23)

- DMC TV Launcher: Home, Apps, Media Library, Settings, Search, Favorites, Power Menu, Controller Test
- Controller keyboard for all apps
- Nintendo button learning during first launch
- DMC Stream for Android with browser, cursor controls, ad filtering, pop-up blocking and history
- Logo, icons, boot logo and animation
- System add-on for LineageOS recovery
- DMC TV OS boot entry for Hekate 6.5.6
