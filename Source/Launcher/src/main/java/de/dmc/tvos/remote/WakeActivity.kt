package de.dmc.tvos.remote

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Schaltet den Bildschirm ein. Ein Sperrbildschirm ohne PIN wird geschlossen, einer mit PIN bleibt bestehen. */
class WakeActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setShowWhenLocked(true); setTurnScreenOn(true)
        val k = getSystemService(KeyguardManager::class.java)
        if (k.isKeyguardLocked && !k.isKeyguardSecure) k.requestDismissKeyguard(this, null)
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 700)
    }
}
