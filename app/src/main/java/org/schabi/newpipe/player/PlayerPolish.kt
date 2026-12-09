package org.schabi.newpipe.player

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import org.schabi.newpipe.databinding.PlayerBinding
import org.schabi.newpipe.util.FloatingBar

/**
 * Small motion touches for the player: round buttons squash and spring back when pressed, and
 * the controls settle into place (centre buttons grow in, top and bottom rows glide in) when
 * they appear, instead of only fading.
 */
object PlayerPolish {
    private val spring = FloatingBar.SpringInterpolator(0.55f)

    @SuppressLint("ClickableViewAccessibility")
    fun attachRoundPress(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(110)
                        .setInterpolator(null).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(460)
                        .setInterpolator(spring).start()
            }
            false
        }
    }

    /** Call just before the controls are shown; does nothing if they are already showing. */
    fun settleIn(binding: PlayerBinding) {
        val root = binding.playbackControlRoot
        if (root.visibility == View.VISIBLE && root.alpha > 0.05f) {
            return
        }
        val shift = 8 * root.resources.displayMetrics.density
        binding.playButtons.apply {
            animate().cancel()
            scaleX = 0.88f
            scaleY = 0.88f
            animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(spring).start()
        }
        binding.topControls.apply {
            animate().cancel()
            translationY = -shift
            animate().translationY(0f).setDuration(320).setInterpolator(spring).start()
        }
        binding.bottomControls.apply {
            animate().cancel()
            translationY = shift
            animate().translationY(0f).setDuration(320).setInterpolator(spring).start()
        }
    }
}
