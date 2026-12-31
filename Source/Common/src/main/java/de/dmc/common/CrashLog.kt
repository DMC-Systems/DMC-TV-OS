package de.dmc.common

import android.content.Context
import android.os.Build
import java.io.File
import java.util.Date

/** Schreibt Abstuerze nur lokal in den App-Speicher. Es wird nichts uebertragen. */
object CrashLog {
    private var installed = false
    private fun file(c: Context) = File(c.filesDir, "fehler.log")

    fun install(c: Context) {
        if (installed) return
        installed = true
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> add(c, "Absturz in ${t.name}", e); next?.uncaughtException(t, e) }
    }

    fun add(c: Context, what: String, e: Throwable? = null) {
        runCatching {
            val f = file(c)
            if (f.length() > 200_000) f.writeText(f.readText().takeLast(100_000))
            f.appendText("${Date()} | Android ${Build.VERSION.RELEASE} | $what\n${e?.stackTraceToString().orEmpty()}\n")
        }
    }

    fun read(c: Context): String = runCatching { file(c).readText() }.getOrDefault("")
    fun clear(c: Context) { file(c).delete() }
}
