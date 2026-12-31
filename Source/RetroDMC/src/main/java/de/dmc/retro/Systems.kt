package de.dmc.retro

import java.io.File

/** Datei, die ein Emulator zusaetzlich braucht. Sie wird nie mitgeliefert. */
class Bios(val names: List<String>, val required: Boolean, val what: String)

/**
 * Eine Konsole. [core] ist der mitgelieferte Emulator-Kern, [repo] der Name in den libretro-Datenbanken, [opts] sind Startwerte fuer die Switch.
 * [cart]: Pruefsumme der ganzen Datei ist als Spielkennung brauchbar.
 */
class Sys(
    val id: String, val folder: String, val name: String, val short: String, val maker: String, val year: Int, val color: Int, val core: String, val exts: Set<String>,
    val repo: String, val cart: Boolean = false, val test: Boolean = false, val players: Int = 2, val zip: Boolean = false, val stick: Boolean = false, val touch: Boolean = false, val pointer: Boolean = touch,
    val bios: List<Bios> = emptyList(), val opts: Map<String, String> = emptyMap(), val header: Int = 0,
) {
    val special get() = core.isEmpty()
    val dir get() = File(Dirs.roms, folder)
    /** Fehlt ein Pflicht-BIOS, sagt RetroDMC das vor dem Start statt mit einem schwarzen Bild. */
    fun missingBios() = bios.filter { b -> b.required && b.names.none { File(Dirs.bios, it).exists() } }
}

object Systems {
    private fun s(v: String) = v.split(" ").toSet()
    val emulated = listOf(
        Sys("nes", "NES", "Nintendo Entertainment System", "NES", "Nintendo", 1983, 0xFFC8102E.toInt(), "fceumm", s("nes unf unif fds"), "Nintendo - Nintendo Entertainment System", cart = true, players = 4, zip = true, header = 16,
            bios = listOf(Bios(listOf("disksys.rom"), false, "Famicom Disk System"))),
        Sys("snes", "SNES", "Super Nintendo", "SNES", "Nintendo", 1990, 0xFF6B5BD2.toInt(), "snes9x", s("sfc smc fig swc bs st"), "Nintendo - Super Nintendo Entertainment System", cart = true, players = 5, zip = true, header = 512),
        Sys("n64", "N64", "Nintendo 64", "N64", "Nintendo", 1996, 0xFF1B8A3A.toInt(), "mupen64plus_next_gles3", s("z64 n64 v64"), "Nintendo - Nintendo 64", cart = true, players = 4, zip = true, stick = true,
            opts = mapOf("mupen64plus-43screensize" to "640x480", "mupen64plus-cpucore" to "dynamic_recompiler", "mupen64plus-ThreadedRenderer" to "True")),
        Sys("gb", "GB", "Game Boy", "GAME BOY", "Nintendo", 1989, 0xFF8BAC0F.toInt(), "gambatte", s("gb dmg"), "Nintendo - Game Boy", cart = true, players = 1, zip = true),
        Sys("gbc", "GBC", "Game Boy Color", "GAME BOY COLOR", "Nintendo", 1998, 0xFF00A7B5.toInt(), "gambatte", s("gbc cgb"), "Nintendo - Game Boy Color", cart = true, players = 1, zip = true),
        Sys("gba", "GBA", "Game Boy Advance", "GAME BOY ADVANCE", "Nintendo", 2001, 0xFF4B3FA0.toInt(), "mgba", s("gba agb"), "Nintendo - Game Boy Advance", cart = true, players = 1, zip = true,
            bios = listOf(Bios(listOf("gba_bios.bin"), false, "Original-BIOS"))),
        Sys("nds", "NDS", "Nintendo DS", "NINTENDO DS", "Nintendo", 2004, 0xFF9AA3AD.toInt(), "melondsds", s("nds"), "Nintendo - Nintendo DS", cart = true, players = 1, touch = true,
            bios = listOf(Bios(listOf("bios7.bin", "bios9.bin", "firmware.bin"), false, "Original-BIOS")), opts = mapOf("melonds_touch_mode" to "touch", "melonds_threaded_renderer" to "enabled", "melonds_screen_layout1" to "left-right", "melonds_screen_layout2" to "top-bottom", "melonds_homebrew_sdcard" to "disabled", "melonds_dsi_sdcard" to "disabled")),
        Sys("3ds", "3DS", "Nintendo 3DS", "NINTENDO 3DS", "Nintendo", 2011, 0xFFD12228.toInt(), "citra", s("3ds 3dsx cci cxi app"), "Nintendo - Nintendo 3DS", test = true, players = 1, stick = true, touch = true),
        Sys("gc", "GameCube", "Nintendo GameCube", "GAMECUBE", "Nintendo", 2001, 0xFF6A5FAC.toInt(), "dolphin", s("iso gcm gcz rvz ciso dol elf"), "Nintendo - GameCube", test = true, players = 4, stick = true),
        Sys("wii", "Wii", "Nintendo Wii", "Wii", "Nintendo", 2006, 0xFF34BEED.toInt(), "dolphin", s("iso wbfs rvz gcz wad ciso dol elf"), "Nintendo - Wii", test = true, players = 4, stick = true),
        // Verschluesselte Disc-Abbilder (.wud, .wux) brauchen eigene Schluessel in BIOS/Cemu/keys.txt. Die liefert RetroDMC nicht.
        Sys("wiiu", "WiiU", "Nintendo Wii U", "Wii U", "Nintendo", 2012, 0xFF009AC7.toInt(), "cemu", s("wua wud wux iso rpx tmd elf"), "Nintendo - Wii U", test = true, players = 4, stick = true, touch = true, pointer = false,
            opts = mapOf("cemu_console_language" to "German", "cemu_log_to_file" to "disabled", "cemu_next_screen_layout_button" to "Select + L3")),
        Sys("ps1", "PS1", "PlayStation", "PlayStation", "Sony", 1994, 0xFF7D8590.toInt(), "pcsx_rearmed", s("cue m3u chd pbp iso img ccd exe"), "Sony - PlayStation", players = 4, stick = true,
            bios = listOf(Bios(listOf("scph5501.bin", "scph5502.bin", "scph5500.bin", "scph1001.bin", "scph7001.bin", "scph101.bin"), false, "PlayStation-BIOS"))),
        Sys("ps2", "PS2", "PlayStation 2", "PlayStation 2", "Sony", 2000, 0xFF1F3FBF.toInt(), "play", s("iso chd cso isz elf"), "Sony - PlayStation 2", test = true, stick = true),
        Sys("psp", "PSP", "PlayStation Portable", "PSP", "Sony", 2004, 0xFF3A6EA5.toInt(), "ppsspp", s("iso cso chd pbp prx elf"), "Sony - PlayStation Portable", players = 1, stick = true, opts = mapOf("ppsspp_internal_resolution" to "480x272")),
        Sys("ms", "Sega", "Sega Master System", "MASTER SYSTEM", "Sega", 1985, 0xFFD7263D.toInt(), "genesis_plus_gx", s("sms sg gg"), "Sega - Master System - Mark III", cart = true, zip = true),
        Sys("md", "Sega", "Sega Mega Drive", "MEGA DRIVE", "Sega", 1988, 0xFF2456A6.toInt(), "genesis_plus_gx", s("md gen smd bin 68k"), "Sega - Mega Drive - Genesis", cart = true, players = 4, zip = true),
        Sys("dc", "Dreamcast", "Sega Dreamcast", "Dreamcast", "Sega", 1998, 0xFFF26A21.toInt(), "flycast", s("gdi cdi chd cue m3u elf"), "Sega - Dreamcast", players = 4, stick = true, bios = listOf(Bios(listOf("dc/dc_boot.bin", "dc_boot.bin"), false, "Dreamcast-BIOS"))),
        Sys("arcade", "Arcade", "Arcade", "ARCADE", t("Spielhalle", "Arcade"), 1978, 0xFFF2B705.toInt(), "fbneo", s("zip"), "FBNeo - Arcade Games", players = 4, bios = listOf(Bios(listOf("neogeo.zip"), false, "Neo Geo"))),
    )
    val android = Sys("android", "", t("Android-Spiele", "Android games"), "ANDROID", "", 0, 0xFF3DDC84.toInt(), "", emptySet(), "")
    val favs = Sys("favs", "", t("Favoriten", "Favourites"), t("FAVORITEN", "FAVOURITES"), "", 0, 0xFFE50914.toInt(), "", emptySet(), "")
    val recent = Sys("recent", "", t("Zuletzt gespielt", "Last played"), t("ZULETZT GESPIELT", "LAST PLAYED"), "", 0, 0xFF8E5BD0.toInt(), "", emptySet(), "")
    val folders = emulated.map { it.folder }.distinct()
    private val byId = (emulated + android + favs + recent).associateBy { it.id }
    fun of(id: String) = byId.getValue(id)
    fun maybe(id: String) = byId[id]

    /** Konsole einer Datei: Ordner bestimmt die Auswahl, bei Sega entscheidet die Endung. */
    fun match(folder: String, ext: String) = emulated.firstOrNull { it.folder.equals(folder, true) && ext in it.exts }
    fun canZip(folder: String) = emulated.any { it.folder.equals(folder, true) && it.zip }
}
