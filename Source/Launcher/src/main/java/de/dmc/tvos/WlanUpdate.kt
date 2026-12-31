package de.dmc.tvos

import android.content.Context
import java.io.File

/** Schalter fuer den Dienst dmc_updated aus dem System-Add-on. Der Dienst prueft bei jeder Verbindung, ob die Datei OFF existiert. */
object WlanUpdate {
    private const val OFF = "wlan_update_off"
    val installed get() = File("/product/etc/init/dmc_update.rc").exists()
    private fun file(c: Context) = File(c.createDeviceProtectedStorageContext().filesDir, OFF)
    fun on(c: Context) = !file(c).exists()
    fun set(c: Context, on: Boolean) { if (on) file(c).delete() else runCatching { file(c).createNewFile() } }
}
