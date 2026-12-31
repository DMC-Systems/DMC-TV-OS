package de.dmc.tvos

enum class Category(val label: String) {
    MOVIES("Filme & Serien"), ANIME("Anime"), VIDEO("Videos & Livestreams"), MUSIC("Musik"),
    MEDIA("Mediencenter"), GAMES("Spiele"), OTHER("Sonstige")
}

/** Offizielle Paketnamen, geprueft gegen Google Play am 23.12.2026. `alt` = Android-TV- oder Regionalvariante. */
class Service(val name: String, val pkg: String, val category: Category, val web: String, vararg val alt: String)

object Catalog {
    const val STREAM = "de.dmc.stream"
    const val RETRO = "de.dmc.retro"
    val services = listOf(
        Service("Netflix", "com.netflix.mediaclient", Category.MOVIES, "https://www.netflix.com", "com.netflix.ninja"),
        Service("Disney+", "com.disney.disneyplus", Category.MOVIES, "https://www.disneyplus.com"),
        Service("HBO Max", "com.wbd.stream", Category.MOVIES, "https://www.hbomax.com"),
        Service("Prime Video", "com.amazon.avod.thirdpartyclient", Category.MOVIES, "https://www.primevideo.com", "com.amazon.amazonvideo.livingroom"),
        Service("Apple TV", "com.apple.atve.androidtv.appletv", Category.MOVIES, "https://tv.apple.com"),
        Service("Paramount+", "com.cbs.ca", Category.MOVIES, "https://www.paramountplus.com", "com.cbs.app"),
        Service("Joyn", "de.prosiebensat1digital.seventv", Category.MOVIES, "https://www.joyn.de"),
        Service("RTL+", "de.rtli.tvnow", Category.MOVIES, "https://plus.rtl.de"),
        Service("ARD Mediathek", "de.swr.avp.ard", Category.MOVIES, "https://www.ardmediathek.de"),
        Service("ZDFmediathek", "com.zdf.android.mediathek", Category.MOVIES, "https://www.zdf.de"),
        Service("Crunchyroll", "com.crunchyroll.crunchyroid", Category.ANIME, "https://www.crunchyroll.com/de"),
        Service("DMC Stream", STREAM, Category.ANIME, ""),
        Service("RetroDMC", RETRO, Category.GAMES, ""),
        Service("YouTube", "com.google.android.youtube", Category.VIDEO, "https://www.youtube.com", "com.google.android.youtube.tv"),
        Service("Twitch", "tv.twitch.android.app", Category.VIDEO, "https://www.twitch.tv"),
        Service("Spotify", "com.spotify.music", Category.MUSIC, "https://open.spotify.com", "com.spotify.tv.android"),
        Service("YouTube Music", "com.google.android.apps.youtube.music", Category.MUSIC, "https://music.youtube.com"),
        Service("Kodi", "org.xbmc.kodi", Category.MEDIA, "https://kodi.tv/download/android/"),
        Service("VLC", "org.videolan.vlc", Category.MEDIA, "https://www.videolan.org/vlc/download-android.html"),
        Service("Plex", "com.plexapp.android", Category.MEDIA, "https://www.plex.tv/media-server-downloads/"),
        Service("Jellyfin", "org.jellyfin.mobile", Category.MEDIA, "https://jellyfin.org/downloads/", "org.jellyfin.androidtv"),
    )
    fun of(pkg: String) = services.firstOrNull { it.pkg == pkg || pkg in it.alt }
}
