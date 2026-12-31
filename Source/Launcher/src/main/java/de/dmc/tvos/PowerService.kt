package de.dmc.tvos

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.TargetApi
import android.content.Intent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import de.dmc.common.CrashLog
import de.dmc.tvos.mapper.GameMapper
import de.dmc.tvos.remote.Remote

/**
 * DMC-Systemdienst: Standby, Power-Menue, Smartphone-Fernbedienung und GameMapper ueber die offizielle Android-Schnittstelle.
 * Liest keine Bildschirminhalte. Der GameMapper wertet Controller-Tasten aus und erkennt die App im Vordergrund am Paketnamen. Android startet ihn nach dem Hochfahren selbst.
 */
class PowerService : AccessibilityService() {
    /** Textfeld, das gerade am Fernseher aktiv ist. */
    var editor: EditorInfo? = null; private set
    private var remoteServer: Remote? = null
    private var gameMapper: GameMapper? = null

    override fun onServiceConnected() { instance = this; Profiles.watch(this); apply() }
    override fun onUnbind(i: Intent?): Boolean { instance = null; apply(); return super.onUnbind(i) }
    override fun onDestroy() { instance = null; apply(); super.onDestroy() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) { gameMapper?.event(e ?: return) }
    override fun onKeyEvent(e: KeyEvent): Boolean = gameMapper?.key(e) ?: false
    @TargetApi(34) override fun onMotionEvent(e: MotionEvent) { gameMapper?.motion(e) }
    override fun onInterrupt() = Unit
    override fun dump(f: java.io.FileDescriptor?, w: java.io.PrintWriter, a: Array<out String>?) { gameMapper?.dump(w) }

    /** Startet oder beendet Webserver und GameMapper passend zu den Einstellungen. */
    private fun apply() {
        val want = instance === this && Remote.prefs(this).getBoolean("on", true)
        if (want && remoteServer == null) remoteServer = Remote(this).also { it.start() }
        else if (!want) { val r = remoteServer; remoteServer = null; r?.stop() }
        Remote.changed()
        val map = instance === this && GameMapper.enabled(this)
        if (map && gameMapper == null) { CrashLog.install(applicationContext); gameMapper = GameMapper(this).also { it.start() } }
        else if (!map) { val g = gameMapper; gameMapper = null; g?.stop() }
    }

    @TargetApi(33) override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(a: EditorInfo, restarting: Boolean) { editor = a.takeIf { it.inputType != 0 }; if (!restarting) remoteServer?.pushState() }
        override fun onFinishInput() { editor = null; remoteServer?.pushState() }
    }

    companion object {
        @Volatile private var instance: PowerService? = null
        val active get() = instance != null
        val remote get() = instance?.remoteServer
        val mapper get() = instance?.gameMapper
        fun standby() = instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
        fun dialog() = instance?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) ?: false
        fun apply() { instance?.apply() }
    }
}
