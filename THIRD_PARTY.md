# Third-party components

## Not included; downloaded from official sources during SD card preparation

| Component | License | Source |
| --- | --- | --- |
| Hekate 6.5.6 and Nyx 1.9.5 | GPL-2.0 | https://github.com/CTCaer/hekate |
| LineageOS 22.2 for nx_tab, including boot files | Mostly Apache-2.0 and GPL-2.0, plus proprietary drivers | https://download.lineageos.org/devices/nx_tab/builds |
| MindTheGapps 15 arm64 | Includes proprietary Google apps | https://github.com/MindTheGapps/15.0.0-arm64 |
| Android Platform-Tools (adb) | Google terms | https://developer.android.com/tools/releases/platform-tools |

## Included in the release package

| Component | License | Source |
| --- | --- | --- |
| toybox (used by the add-on during installation only) | 0BSD | https://landley.net/toybox/, binary from MindTheGapps |

The `update-binary` installer follows the approach used by MindTheGapps.

## Included in source code

| Component | License | Location |
| --- | --- | --- |
| libretro.h, libretro_vulkan.h | MIT, license text in the files | `Source/RetroDMC/src/main/jni` |
| Audiowide, Bungee, Press Start 2P fonts | OFL 1.1, license text included | `Source/RetroDMC/src/main/assets/fonts` |
| Homebrew Hub game list (links only) | Listed per game | `Source/RetroDMC/src/main/assets/store.json` |

## RetroDMC

Building RetroDMC downloads emulator cores from https://buildbot.libretro.com. They use their own licenses (GPL-2.0, GPL-3.0, MPL-2.0, MIT). **Snes9x, Genesis Plus GX and FBNeo may not be distributed commercially.** The libretro-database is licensed under CC BY-SA 4.0. Distributing a built RetroDMC APK requires compliance with the applicable licenses, including offering corresponding source code for GPL cores.
