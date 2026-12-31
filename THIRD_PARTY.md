# Fremde Bestandteile

## Nicht enthalten, wird beim Vorbereiten der Karte von der offiziellen Quelle geladen

| Bestandteil | Lizenz | Quelle |
| --- | --- | --- |
| Hekate 6.5.6 und Nyx 1.9.5 | GPL-2.0 | https://github.com/CTCaer/hekate |
| LineageOS 22.2 für nx_tab, samt Bootdateien | überwiegend Apache-2.0 und GPL-2.0, dazu proprietäre Treiber | https://download.lineageos.org/devices/nx_tab/builds |
| MindTheGapps 15 arm64 | enthält proprietäre Google-Apps | https://github.com/MindTheGapps/15.0.0-arm64 |
| Android Platform-Tools (adb) | Bedingungen von Google | https://developer.android.com/tools/releases/platform-tools |

## Im Release-Paket enthalten

| Bestandteil | Lizenz | Quelle |
| --- | --- | --- |
| toybox (Programm im Add-on, nur während der Installation benutzt) | 0BSD | https://landley.net/toybox/, Binärdatei aus MindTheGapps |

Der Ablauf des Installers `update-binary` orientiert sich am Installer von MindTheGapps.

## Im Quellcode enthalten

| Bestandteil | Lizenz | Ort |
| --- | --- | --- |
| libretro.h, libretro_vulkan.h | MIT, Text in den Dateien | `Source/RetroDMC/src/main/jni` |
| Schriften Audiowide, Bungee, Press Start 2P | OFL 1.1, Text liegt bei | `Source/RetroDMC/src/main/assets/fonts` |
| Spieleliste des Homebrew Hub (nur Verweise) | je Spiel angegeben | `Source/RetroDMC/src/main/assets/store.json` |

## RetroDMC

Wer RetroDMC selbst baut, lädt Emulator-Kerne von https://buildbot.libretro.com. Sie stehen unter eigenen Lizenzen (GPL-2.0, GPL-3.0, MPL-2.0, MIT). **Snes9x, Genesis Plus GX und FBNeo dürfen nicht kommerziell verbreitet werden.** Die Spieledatenbank libretro-database steht unter CC BY-SA 4.0. Eine fertige RetroDMC-APK darfst du nur weitergeben, wenn du diese Lizenzen einhältst, bei GPL also auch den passenden Quellcode der Kerne anbietest.
