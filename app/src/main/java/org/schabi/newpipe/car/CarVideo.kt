package org.schabi.newpipe.car

import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Speed
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.PreferenceManager
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout
import com.google.android.exoplayer2.video.VideoSize
import org.schabi.newpipe.R
import org.schabi.newpipe.player.Player

/**
 * Shows the video PlaYt is playing on an Android Auto screen.
 *
 * Video plays there only while "Parked mode" is on in Settings; switching it off pauses the
 * video. As a safeguard, if the connected screen reports that the vehicle is actually moving,
 * the video pauses too, until it stops again. A rig that reports no speed (a workout bike, a
 * test bench) is never treated as moving.
 */
class CarVideoService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = CarVideoScreen(carContext)
    }
}

/** Whether video may play on the car screen: the Settings switch. */
object CarVideoPrefs {
    fun parkedMode(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.playt_auto_parked_key), false)
}

private class CarVideoScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private companion object {
        const val TAG = "CarVideo"
        /** Above this the vehicle counts as moving: ~7 km/h, clear of GPS jitter. */
        const val MOVING_MPS = 2f
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = PreferenceManager.getDefaultSharedPreferences(carContext)
    private val output = CarVideoOutput(carContext)

    private var moving = false
    private var pausedByGate = false
    private var shownPlaying: Boolean? = null
    private var shownState: String? = null

    private val speedListener = OnCarDataAvailableListener<Speed> { speed ->
        val mps = speed.rawSpeedMetersPerSecond.takeIf { it.status == CarValue.STATUS_SUCCESS }?.value
            ?: speed.displaySpeedMetersPerSecond.takeIf { it.status == CarValue.STATUS_SUCCESS }?.value
        val nowMoving = mps != null && mps > MOVING_MPS
        main.post {
            if (nowMoving != moving) {
                moving = nowMoving
                applyGate()
            }
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == carContext.getString(R.string.playt_auto_parked_key)) main.post { applyGate() }
    }

    /** Keeps the screen in step with the player: new videos, play/pause, a new player. */
    private val ticker = object : Runnable {
        override fun run() {
            output.follow(Player.getCurrent())
            refresh()
            main.postDelayed(this, 1000)
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(output)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .addSpeedListener(ContextCompat.getMainExecutor(carContext), speedListener)
        } catch (e: Exception) {
            // no speed from this screen: it is never treated as moving
            Log.d(TAG, "no speed data: $e")
        }
        applyGate()
        main.post(ticker)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        main.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .removeSpeedListener(speedListener)
        } catch (_: Exception) {
        }
        output.release()
    }

    private fun allowed() = CarVideoPrefs.parkedMode(carContext) && !moving

    /** Pause when video isn't allowed; resume what we paused once it is again. */
    private fun applyGate() {
        val player = Player.getCurrent()
        if (!allowed()) {
            if (player != null && player.isPlaying) {
                player.pause()
                pausedByGate = true
            }
        } else if (pausedByGate) {
            pausedByGate = false
            player?.play()
        }
        refresh()
    }

    private fun stateText(player: Player?): String? = when {
        !CarVideoPrefs.parkedMode(carContext) -> carContext.getString(R.string.playt_auto_parked_off)
        moving -> carContext.getString(R.string.playt_auto_moving)
        player == null -> carContext.getString(R.string.playt_auto_nothing)
        else -> null
    }

    private fun refresh() {
        val player = Player.getCurrent()
        // something started playing while it isn't allowed (from the phone or a button)
        if (!allowed() && player != null && player.isPlaying) {
            player.pause()
            pausedByGate = true
        }
        val state = stateText(player)
        output.setMessage(state)
        val playing = player?.isPlaying == true
        if (playing != shownPlaying || state != shownState) {
            shownPlaying = playing
            shownState = state
            invalidate()
        }
    }

    private fun icon(res: Int) =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    private fun action(res: Int, onClick: () -> Unit) =
        Action.Builder().setIcon(icon(res)).setOnClickListener { onClick() }.build()

    override fun onGetTemplate(): Template {
        val player = Player.getCurrent()
        val playing = player?.isPlaying == true
        val strip = ActionStrip.Builder()
            .addAction(action(R.drawable.playt_np_rewind) { player?.fastRewind() })
            .addAction(action(if (playing) R.drawable.playt_np_pause else R.drawable.playt_np_play) {
                val p = Player.getCurrent() ?: return@action
                if (p.isPlaying) {
                    p.pause()
                } else if (allowed()) {
                    pausedByGate = false
                    p.play()
                }
                refresh()
            })
            .addAction(action(R.drawable.playt_np_forward) { player?.fastForward() })
            .addAction(action(R.drawable.playt_np_next) { player?.playNext() })
            .build()
        return NavigationTemplate.Builder().setActionStrip(strip).build()
    }
}

/**
 * Draws the player's video on the car's surface. A private virtual display on that surface hosts
 * a [Presentation] with an aspect-fitting frame, so the video keeps its shape (letterboxed)
 * instead of being stretched to the screen.
 */
private class CarVideoOutput(private val context: Context) : SurfaceCallback {
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var frame: AspectRatioFrameLayout? = null
    private var message: TextView? = null
    private var videoSurface: SurfaceView? = null
    private var player: Player? = null

    private val videoListener = object : com.google.android.exoplayer2.Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) = fit(videoSize)
    }

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        val surface = container.surface ?: return
        release()
        val dm = context.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay(
            "Justream car", container.width, container.height, container.dpi, surface, 0
        )
        display = vd
        val p = Presentation(context, vd.display)
        val root = FrameLayout(p.context).apply { setBackgroundColor(Color.BLACK) }
        val f = AspectRatioFrameLayout(p.context)
        val sv = SurfaceView(p.context)
        f.addView(sv, FrameLayout.LayoutParams(-1, -1))
        root.addView(f, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        val m = TextView(p.context).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setBackgroundColor(0xB3000000.toInt())
            setPadding(48, 32, 48, 32)
            visibility = View.GONE
        }
        root.addView(m, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        p.setContentView(root)
        sv.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = attach()
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
            override fun surfaceDestroyed(holder: SurfaceHolder) = detach()
        })
        frame = f
        message = m
        videoSurface = sv
        presentation = p
        try {
            p.show()
        } catch (e: Exception) {
            Log.w("CarVideo", "can't show on the car surface", e)
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) = release()

    /** Follow [current] when the player changes (a new one after the old was closed). */
    fun follow(current: Player?) {
        if (current === player) return
        detach()
        player = current
        attach()
    }

    fun setMessage(text: String?) {
        val m = message ?: return
        m.text = text ?: ""
        m.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun attach() {
        val p = player ?: Player.getCurrent().also { player = it } ?: return
        val surface = videoSurface?.holder?.surface ?: return
        if (!surface.isValid) return
        val exo = p.exoPlayer ?: return
        exo.setVideoSurface(surface)
        exo.addListener(videoListener)
        fit(exo.videoSize)
    }

    /** Give the video back to the phone's player view, if it has one. */
    private fun detach() {
        val p = player ?: return
        val exo = p.exoPlayer ?: return
        exo.removeListener(videoListener)
        videoSurface?.holder?.surface?.let { exo.clearVideoSurface(it) }
        p.binding?.surfaceView?.holder?.surface?.takeIf { it.isValid }?.let { exo.setVideoSurface(it) }
    }

    private fun fit(size: VideoSize) {
        if (size.width <= 0 || size.height <= 0) return
        var aspect = size.width * size.pixelWidthHeightRatio / size.height
        if (size.unappliedRotationDegrees % 180 != 0) aspect = 1f / aspect
        frame?.setAspectRatio(aspect)
    }

    fun release() {
        detach()
        try {
            presentation?.dismiss()
        } catch (_: Exception) {
        }
        presentation = null
        display?.release()
        display = null
        frame = null
        message = null
        videoSurface = null
    }
}
