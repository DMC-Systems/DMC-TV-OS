package de.dmc.tvos

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import de.dmc.common.Action
import de.dmc.common.DmcActivity
import de.dmc.common.KeyMap
import de.dmc.common.Ui

/** Schlanker Player fuer lokale Dateien auf Basis des Android-Hardwaredecoders. A: Pause, links/rechts: 10 s springen. */
class PlayerActivity : DmcActivity() {
    private lateinit var video: VideoView
    private lateinit var info: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        keys = KeyMap.decode(getSharedPreferences("dmc", MODE_PRIVATE).getString("keys", ""))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val uri: Uri = intent.data ?: return finish()
        video = VideoView(this)
        info = Ui.text(this, intent.getStringExtra("title").orEmpty(), 22, bold = true).apply { setPadding(Ui.px(30), Ui.px(26), Ui.px(30), 0) }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)); addView(info)
        })
        val mc = MediaController(this); mc.setAnchorView(video); video.setMediaController(mc)
        video.setOnPreparedListener { video.start(); info.animate().alpha(0f).setStartDelay(3000).start() }
        video.setOnCompletionListener { finish() }
        video.setOnErrorListener { _, what, extra ->
            toast("Diese Datei kann nicht abgespielt werden ($what/$extra). VLC unterstützt mehr Formate."); finish(); true
        }
        video.setVideoURI(uri)
        b?.getInt("pos")?.let(video::seekTo)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("pos", video.currentPosition) }

    override fun onRemoteKey(code: Int): Boolean {
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (video.isPlaying) video.pause() else video.start()
            KeyEvent.KEYCODE_MEDIA_REWIND -> video.seekTo((video.currentPosition - 10_000).coerceAtLeast(0))
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> video.seekTo(video.currentPosition + 10_000)
            else -> return super.onRemoteKey(code)
        }
        return true
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        when {
            keys.actionOf(e.keyCode) == Action.CONFIRM || e.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (down && e.repeatCount == 0) if (video.isPlaying) video.pause() else video.start(); return true
            }
            e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) video.seekTo((video.currentPosition - 10_000).coerceAtLeast(0)); return true }
            e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) video.seekTo(video.currentPosition + 10_000); return true }
        }
        return super.dispatchKeyEvent(e)
    }
}
