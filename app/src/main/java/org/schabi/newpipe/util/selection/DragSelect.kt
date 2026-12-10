package org.schabi.newpipe.util.selection

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.recyclerview.widget.RecyclerView
import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/**
 * Long-press to select, then drag to select more: the way photo galleries work.
 *
 * The long-pressed item starts the selection (or joins it); while the finger stays down,
 * every item between it and the finger is selected, and the list scrolls when the finger
 * nears its top or bottom edge. Lifting the finger keeps the selection.
 */
class DragSelect<K : Serializable>(
    private val list: RecyclerView,
    private val selection: SelectionController<K>,
    /** The selection key of the item at an adapter position, or null if it can't be selected. */
    private val keyAt: (Int) -> K?,
) : RecyclerView.OnItemTouchListener {

    private var downPosition = RecyclerView.NO_POSITION
    private var anchor = RecyclerView.NO_POSITION
    private var reached = RecyclerView.NO_POSITION
    private var before: Set<K> = emptySet()
    private var dragging = false
    private var lastX = 0f
    private var lastY = 0f
    private var scrollStep = 0

    private val edge = 72 * list.resources.displayMetrics.density
    private val maxStep = 24 * list.resources.displayMetrics.density

    private val autoScroll = object : Runnable {
        override fun run() {
            if (!dragging || scrollStep == 0) return
            list.scrollBy(0, scrollStep)
            extendTo(lastX, lastY)
            list.postOnAnimation(this)
        }
    }

    init {
        list.addOnItemTouchListener(this)
    }

    /** Call from the item's long-press: selects [key] and lets a drag extend the selection. */
    fun begin(key: K) {
        if (!selection.isActive) selection.enter()
        before = selection.selectedKeys
        selection.setSelected(before + key)
        anchor = if (downPosition != RecyclerView.NO_POSITION && keyAt(downPosition) == key) {
            downPosition
        } else {
            RecyclerView.NO_POSITION // keyboard or remote long-press: no drag
        }
        reached = anchor
        dragging = anchor != RecyclerView.NO_POSITION
        if (dragging) list.parent?.requestDisallowInterceptTouchEvent(true)
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                downPosition = rv.findChildViewUnder(e.x, e.y)
                    ?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stop()
        }
        return dragging && e.actionMasked == MotionEvent.ACTION_MOVE
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                lastX = e.x
                lastY = e.y
                extendTo(e.x, e.y)
                val step = when {
                    e.y < edge -> -((edge - e.y) / edge * maxStep)
                    e.y > rv.height - edge -> (e.y - (rv.height - edge)) / edge * maxStep
                    else -> 0f
                }.toInt()
                val wasScrolling = scrollStep != 0
                scrollStep = step
                if (step != 0 && !wasScrolling) rv.postOnAnimation(autoScroll)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stop()
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit

    private fun stop() {
        dragging = false
        scrollStep = 0
        list.removeCallbacks(autoScroll)
    }

    private fun extendTo(x: Float, y: Float) {
        val child = list.findChildViewUnder(x, y.coerceIn(0f, list.height - 1f)) ?: return
        val position = list.getChildAdapterPosition(child)
        if (position == RecyclerView.NO_POSITION || position == reached) return
        reached = position
        val range = (min(anchor, position)..max(anchor, position)).mapNotNull(keyAt)
        selection.setSelected(before + range)
        list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
