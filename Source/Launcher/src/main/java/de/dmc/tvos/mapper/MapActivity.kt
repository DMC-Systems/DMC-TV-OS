package de.dmc.tvos.mapper

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import de.dmc.tvos.PowerService

/** Unsichtbarer Einstieg fuer RetroDMC: startet ein Android-Spiel und oeffnet darueber den Mapping-Editor. Nur fuer Apps mit DMC-Signatur. */
class MapActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = intent.getStringExtra("app").orEmpty(); val m = PowerService.mapper
        if (m == null) Toast.makeText(this, "Der GameMapper ist aus. Einstellungen, Gaming.", Toast.LENGTH_LONG).show()
        else if (p.isEmpty() || !m.editApp(p)) Toast.makeText(this, "Dieses Spiel lässt sich nicht starten.", Toast.LENGTH_LONG).show()
        finish()
    }
}
