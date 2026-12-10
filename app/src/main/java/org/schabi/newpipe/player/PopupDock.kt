package org.schabi.newpipe.player

import android.animation.ValueAnimator
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.RelativeLayout
import androidx.core.content.ContextCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.util.Motion
import org.schabi.newpipe.views.CutoutCardDrawable

/**
 * The popup player's look and docking, the same as the in-app mini player tile:
 *
 * - a thin card frame around the video, with rounded corners outside and in;
 * - let go, it springs to the nearest side;
 * - dragged or flung past a side it tucks away there, leaving a rounded tab with an arrow
 *   (it keeps playing); a tap on the tab brings it back.
 *
 * The popup floats over other apps, so it can't blur what's behind it (an app can't read other
 * apps' pixels): it has no frosted band, unlike the mini player.
 */
class PopupDock(private val player: Player) {

    private companion object {
        const val FRAME_DP = 4f
        const val HOLE_RADIUS_DP = 12f
        const val EDGE_DP = 10f
        const val PEEK_DP = 26f
        const val STASH_SHARE = 0.35f
        const val STASH_FLING_DP = 900f
    }

    private val d = player.context.resources.displayMetrics.density

    /** Width of the frame around the video, px; the window is this much bigger each side. */
    val frame: Int = Math.round(FRAME_DP * d)

    var isStashed = false
        private set
    private var right = true
    private var tab: ImageView? = null
    private var animator: ValueAnimator? = null
    private var card: CutoutCardDrawable? = null

    // what the player's root had before it became the popup, to put back afterwards
    private var savedBackground: Drawable? = null
    private var savedForeground: Drawable? = null
    private var looked = false

    private val params: WindowManager.LayoutParams? get() = player.popupLayoutParams
    private val root: View get() = player.rootView

    // ------------------------------------------------------------------ look

    /** Dress the popup as a card of [width] x [height] (the window size, frame included). */
    fun applyLook(width: Int, height: Int) {
        val ctx = player.context
        if (!looked) {
            looked = true
            savedBackground = root.background
            savedForeground = root.foreground
        }
        val radius = ctx.resources.getDimension(R.dimen.radius_m)
        val hole = RectF(frame.toFloat(), frame.toFloat(),
            (width - frame).toFloat(), (height - frame).toFloat())
        val c = card ?: CutoutCardDrawable(
            ContextCompat.getColor(ctx, R.color.palette_dark_surface_high),
            ContextCompat.getColor(ctx, R.color.on_video_edge_soft),
            Math.max(1f, d * 0.5f), radius, hole, HOLE_RADIUS_DP * d
        ).also { card = it }
        c.setHole(hole, HOLE_RADIUS_DP * d)
        // black behind the video, inside the rounded outline; the corners stay see-through
        root.background = GradientDrawable().apply {
            cornerRadius = radius
            setColor(ContextCompat.getColor(ctx, R.color.black))
        }
        // drawn over the video: the frame, and the video's rounded corners
        root.foreground = c
        root.setPadding(frame, frame, frame, frame)
    }

    /** Back to the plain player, e.g. when it leaves the popup for the main player. */
    fun removeLook() {
        cancel()
        isStashed = false
        showTab()
        if (!looked) return
        looked = false
        root.background = savedBackground
        root.foreground = savedForeground
        root.setPadding(0, 0, 0, 0)
    }

    // ------------------------------------------------------------------ position

    /** Horizontal range while dragging: most of the way out at either side, to tuck it away. */
    fun dragRangeX(): ClosedFloatingPointRange<Float> {
        val w = (params?.width ?: 0).toFloat()
        return (-w * 0.85f)..(player.screenWidth - w * 0.15f)
    }

    /** The x a tucked-away popup sits at. */
    fun stashX(): Int {
        val w = params?.width ?: 0
        val peek = Math.round(PEEK_DP * d)
        return if (right) player.screenWidth.toInt() - peek else peek - w
    }

    /**
     * The finger let go: spring to the nearest side, or tuck away when let go mostly past one
     * or flung at it.
     *
     * @param velocityX sideways speed, px/s
     */
    fun settle(velocityX: Float) {
        val p = params ?: return
        if (player.isPopupClosing) return
        val edge = EDGE_DP * d
        val minX = edge
        val maxX = player.screenWidth - p.width - edge
        val w = p.width.toFloat()
        val x = p.x.toFloat()
        val fling = STASH_FLING_DP * d
        val onRight = x + w / 2f > player.screenWidth / 2f
        when {
            x - maxX > w * STASH_SHARE || (onRight && velocityX > fling) -> {
                isStashed = true
                right = true
            }
            minX - x > w * STASH_SHARE || (!onRight && velocityX < -fling) -> {
                isStashed = true
                right = false
            }
            else -> {
                isStashed = false
                right = velocityX > fling || (velocityX >= -fling && onRight)
            }
        }
        val toX = if (isStashed) stashX().toFloat() else if (right) maxX else minX
        val maxY = player.screenHeight - p.height - edge
        val toY = p.y.toFloat().coerceIn(edge, maxOf(edge, maxY))
        if (isStashed) player.hideControls(0, 0)
        showTab()
        animateTo(toX, toY)
    }

    /** Bring a tucked-away popup back in, at its side. */
    fun unstash() {
        val p = params ?: return
        if (!isStashed) return
        isStashed = false
        showTab()
        val edge = EDGE_DP * d
        animateTo(if (right) player.screenWidth - p.width - edge else edge, p.y.toFloat())
    }

    private fun animateTo(toX: Float, toY: Float) {
        val p = params ?: return
        cancel()
        val fromX = p.x.toFloat()
        val fromY = p.y.toFloat()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = Motion.SpringInterpolator(0.7f)
            addUpdateListener {
                val f = it.animatedValue as Float
                p.x = (fromX + (toX - fromX) * f).toInt()
                p.y = (fromY + (toY - fromY) * f).toInt()
                if (root.parent != null && !player.isPopupClosing) {
                    player.windowManager?.updateViewLayout(root, p)
                }
            }
            start()
        }
    }

    fun cancel() {
        animator?.cancel()
        animator = null
    }

    // ------------------------------------------------------------------ tab

    /** The tab on a tucked-away popup: a frosted strip with an arrow pointing back in. */
    private fun showTab() {
        val group = root as? RelativeLayout ?: return
        if (tab == null && isStashed) {
            val ctx = player.context
            // the tab sits inside the frame: round it like the video's corners
            val r = HOLE_RADIUS_DP * d
            tab = ImageView(ctx).apply {
                setImageResource(R.drawable.pl_chevron)
                scaleType = ImageView.ScaleType.CENTER
                background = GradientDrawable().apply {
                    cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                    setColor(ContextCompat.getColor(ctx, R.color.on_video_badge))
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        val t = tab ?: return
        if (!isStashed) {
            if (t.parent != null) group.removeView(t)
            return
        }
        val lp = RelativeLayout.LayoutParams(Math.round(PEEK_DP * d),
            RelativeLayout.LayoutParams.MATCH_PARENT)
        lp.addRule(if (right) RelativeLayout.ALIGN_PARENT_LEFT else RelativeLayout.ALIGN_PARENT_RIGHT)
        t.layoutParams = lp
        t.rotation = if (right) 0f else 180f
        if (t.parent == null) group.addView(t)
        t.bringToFront()
    }
}
