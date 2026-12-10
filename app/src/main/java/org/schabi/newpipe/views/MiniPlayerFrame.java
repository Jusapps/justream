package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Root of the video detail page, which doubles as the mini player once the page is collapsed.
 *
 * <p>While the mini player is a floating tile, only the tile takes touches: everything else
 * falls through to the page underneath, so the app can be browsed while the video plays. A
 * one-finger drag on the tile moves it and a pinch resizes it (a pinch on the docked bar pops
 * it out into a tile).</p>
 */
public class MiniPlayerFrame extends FrameLayout {

    /** What the frame needs to know about, and tell, the mini player. */
    public interface Host {
        /** The page is collapsed into the mini player. */
        boolean isMiniPlayer();

        /** The mini player is the floating tile rather than the docked bar. */
        boolean isFloatingTile();

        /** The mini player card, a direct child of this frame. */
        @Nullable
        View miniCard();

        void onTileDrag(float dx, float dy);

        /** @param velocityX sideways speed when let go, px/s */
        void onTileDragEnd(float velocityX);

        /** The tile is tucked away at a side, showing only a tab. */
        boolean isTileStashed();

        /** A tap on the tucked-away tile's tab. */
        void onStashedTap();

        void onMiniPinch(float scaleFactor);

        void onMiniPinchEnd();
    }

    @Nullable
    private Host host;
    private final int touchSlop;
    private final ScaleGestureDetector scaleDetector;

    private boolean passThrough;
    private boolean onCard;
    private boolean dragging;
    /** this touch started on a tucked-away tile: taps bring it back, nothing else gets it */
    private boolean stashedTouch;
    @Nullable
    private android.view.VelocityTracker velocity;
    private boolean pinching;
    private float downRawX;
    private float downRawY;
    private float lastRawX;
    private float lastRawY;
    @Nullable
    private MotionEvent current;

    public MiniPlayerFrame(@NonNull final Context context) {
        this(context, null);
    }

    public MiniPlayerFrame(@NonNull final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(@NonNull final ScaleGestureDetector d) {
                        if (host == null || !onCard) {
                            return false;
                        }
                        dragging = false;
                        if (!pinching) {
                            pinching = true;
                            cancelChildren();
                        }
                        return true;
                    }

                    @Override
                    public boolean onScale(@NonNull final ScaleGestureDetector d) {
                        if (host != null && pinching) {
                            host.onMiniPinch(d.getScaleFactor());
                        }
                        return true;
                    }
                });
        scaleDetector.setQuickScaleEnabled(false);
        // the mini player card draws its soft shadow just outside its own bounds
        setClipChildren(false);
    }

    public void setHost(@Nullable final Host host) {
        this.host = host;
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        final int action = ev.getActionMasked();
        if (host == null || (!host.isMiniPlayer() && !dragging && !pinching)) {
            reset();
            return super.dispatchTouchEvent(ev);
        }

        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            final View card = host.miniCard();
            onCard = card != null && card.getVisibility() == View.VISIBLE
                    && ev.getX() >= card.getLeft() && ev.getX() < card.getRight()
                    && ev.getY() >= card.getTop() && ev.getY() < card.getBottom();
            if (host.isFloatingTile() && !onCard) {
                // not on the tile: let the page underneath have it
                passThrough = true;
                return false;
            }
            downRawX = ev.getRawX();
            downRawY = ev.getRawY();
            lastRawX = downRawX;
            lastRawY = downRawY;
            stashedTouch = onCard && host.isTileStashed();
            if (velocity != null) {
                velocity.recycle();
            }
            velocity = android.view.VelocityTracker.obtain();
        }
        if (passThrough) {
            return false;
        }
        if (velocity != null) {
            final MotionEvent raw = MotionEvent.obtain(ev);
            raw.setLocation(ev.getRawX(), ev.getRawY());
            velocity.addMovement(raw);
            raw.recycle();
        }

        current = ev;
        if (onCard) {
            scaleDetector.onTouchEvent(ev);
        }

        if (pinching) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                pinching = false;
                host.onMiniPinchEnd();
            }
            current = null;
            return true;
        }

        if (onCard && !dragging && host.isFloatingTile()
                && action == MotionEvent.ACTION_MOVE && ev.getPointerCount() == 1
                && Math.hypot(ev.getRawX() - downRawX, ev.getRawY() - downRawY) > touchSlop) {
            dragging = true;
            cancelChildren();
            lastRawX = ev.getRawX();
            lastRawY = ev.getRawY();
        }

        if (dragging) {
            if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() == 1) {
                host.onTileDrag(ev.getRawX() - lastRawX, ev.getRawY() - lastRawY);
                lastRawX = ev.getRawX();
                lastRawY = ev.getRawY();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                float vx = 0f;
                if (velocity != null && action == MotionEvent.ACTION_UP) {
                    velocity.computeCurrentVelocity(1000);
                    vx = velocity.getXVelocity();
                }
                host.onTileDragEnd(vx);
            }
            current = null;
            return true;
        }

        if (stashedTouch) {
            if (action == MotionEvent.ACTION_UP) {
                host.onStashedTap();
            }
            current = null;
            return true;
        }

        current = null;
        final boolean handled = super.dispatchTouchEvent(ev);
        // the tile's own background takes the touch too, so a drag can start anywhere on it
        return handled || (onCard && host.isFloatingTile());
    }

    private void cancelChildren() {
        if (current == null) {
            return;
        }
        final MotionEvent cancel = MotionEvent.obtain(current);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void reset() {
        stashedTouch = false;
        passThrough = false;
        onCard = false;
        dragging = false;
        pinching = false;
    }
}
