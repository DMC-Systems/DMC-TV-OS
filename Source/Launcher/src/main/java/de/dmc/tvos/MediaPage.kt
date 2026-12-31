package de.dmc.tvos

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import de.dmc.common.FocusCard
import de.dmc.common.MediaNames
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import kotlin.concurrent.thread

/** Lokale Filme, Serien und Musik (intern und USB) sowie Mediencenter fuer Netzwerkfreigaben. */
class MediaPage(private val a: MainActivity) {
    private class Item(val title: String, val detail: String, val uri: Uri)
    private enum class Kind(val label: String) { MOVIES("Filme"), SERIES("Serien"), MUSIC("Musik") }
    private val need = if (MainActivity.sdk >= 33) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun view(): View {
        val col = Ui.column(a).apply { setPadding(Ui.px(44), Ui.px(12), Ui.px(28), Ui.px(30)) }
        fun head(s: String) = col.addView(Ui.text(a, s, 19, bold = true), Ui.lp(-1, -2, t = 14, b = 6))
        head("Auf diesem Gerät und USB")
        col.addView(Ui.row(a).apply { Kind.entries.forEach { k -> addView(big(k.label, "Lokale Dateien", k.name) { open(k) }, Ui.lp(Ui.px(250), Ui.px(120), r = 16, t = 6, b = 6)) } })
        head("USB-Speicher und Netzwerkfreigaben")
        val usb = a.getSystemService(StorageManager::class.java).storageVolumes.filter { it.isRemovable }
        col.addView(Ui.row(a).apply {
            addView(big("USB-Speicher", if (usb.isEmpty()) "Nicht angeschlossen" else usb.joinToString { it.getDescription(a) }, "usb") {
                if (usb.isEmpty()) a.toast("Kein USB-Speicher erkannt. Schließe ihn am Dock an.")
                else a.go(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), failed = "Kein Dateibrowser gefunden.")
            }, Ui.lp(Ui.px(250), Ui.px(120), r = 16, t = 6, b = 6))
            addView(big("Netzwerkfreigaben", "SMB, NFS und DLNA über VLC oder Kodi", "net") { shares() }, Ui.lp(Ui.px(250), Ui.px(120), r = 16, t = 6, b = 6))
        })
        head("Mediencenter")
        col.addView(Ui.row(a).apply { a.store.services(Category.MEDIA).forEach { addView(a.tile(it, "media"), Ui.lp(Ui.px(214), Ui.px(120), r = 16, t = 6, b = 6)) } })
        return ScrollView(a).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(col) }
    }

    private fun big(title: String, detail: String, key: String, run: () -> Unit) = FocusCard(a).apply {
        tag = "m:$key"; contentDescription = title
        addView(Ui.column(a).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.px(22), 0, Ui.px(16), 0)
            addView(View(a).apply { background = Ui.round(Ui.accent, 2) }, Ui.lp(Ui.px(26), Ui.px(4), b = 12))
            addView(Ui.text(a, title, 21, bold = true)); addView(Ui.text(a, detail, 14, Ui.DIM).apply { maxLines = 2 }, Ui.lp(-1, -2, t = 6))
        }, FrameLayout.LayoutParams(-1, -1))
        setOnClickListener { run() }
    }

    private fun shares() {
        val apps = listOf("org.videolan.vlc", "org.xbmc.kodi").mapNotNull(a.store::find)
        a.menu("Netzwerkfreigaben", apps.map { app -> MenuItem(app.label, if (app.installed) "Öffnen" else "Installieren") { a.open(app) } },
            "VLC: „Durchsuchen“, dann „Lokales Netzwerk“. Kodi: „Videos“, dann „Dateien“, dann „Videos hinzufügen“.")
    }

    private fun open(k: Kind) {
        if (need.any { a.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            a.requestPermissions(need, 7); return
        }
        thread {
            val items = runCatching { query(k) }.getOrElse { emptyList() }
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                if (items.isEmpty()) a.menu(k.label, listOf(MenuItem("OK") {}), "Keine Dateien gefunden. Kopiere sie in den Ordner Movies, Movies/Serien oder Music.")
                else a.menu(k.label, items.map { i -> MenuItem(i.title, i.detail) { play(i) } })
            }
        }
    }

    private fun query(k: Kind): List<Item> {
        val music = k == Kind.MUSIC
        val base = if (music) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val out = ArrayList<Item>()
        val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.RELATIVE_PATH)
        a.contentResolver.query(base, cols, if (music) "${MediaStore.Audio.Media.IS_MUSIC}!=0" else null, null, "${MediaStore.MediaColumns.DISPLAY_NAME} COLLATE NOCASE")?.use { c ->
            while (c.moveToNext() && out.size < 500) {
                val name = c.getString(1) ?: continue
                if (!music && MediaNames.isEpisode(name, c.getString(3).orEmpty()) != (k == Kind.SERIES)) continue
                out += Item(name.substringBeforeLast('.'), "${c.getLong(2) / 60000} Min.", ContentUris.withAppendedId(base, c.getLong(0)))
            }
        }
        return out
    }

    private fun play(i: Item) = a.startActivity(Intent(a, PlayerActivity::class.java).setData(i.uri).putExtra("title", i.title))
}
