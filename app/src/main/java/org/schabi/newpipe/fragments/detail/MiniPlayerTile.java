package org.schabi.newpipe.fragments.detail;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.schabi.newpipe.util.FloatingBar;
import org.schabi.newpipe.views.CutoutCardDrawable;

/**
 * Geometry of the mini player: either the docked bar at the bottom, or a floating video tile
 * that can be dragged anywhere and pinched to resize, within limits.
 *
 * <p>Positions are in px in the coordinates of the player sheet's parent (the activity's
 * coordinator). The tile's card sits at ({@link #SHADOW_DP}, {@link #SHADOW_DP}) inside the
 * sheet, and the sheet is translated so the card lands where the tile is.</p>
 */
final class MiniPlayerTile {
    private static final String PREF_TILE = "playt_mini_tile";
    private static final String PREF_WIDTH = "playt_mini_tile_width_dp";
    private static final String PREF_RIGHT = "playt_mini_tile_right";
    private static final String PREF_Y = "playt_mini_tile_y";

    /** smallest tile video width; pinching well below it docks the tile into the bar */
    private static final float MIN_DP = 168f;
    private static final float DEFAULT_DP = 224f;
    /** largest tile video width, whatever the screen */
    private static final float MAX_DP = 420f;
    /** and at most this much of the screen's width / height */
    private static final float MAX_WIDTH_SHARE = 0.85f;
    private static final float MAX_HEIGHT_SHARE = 0.6f;
    private static final float PAD_DP = 4f;
    private static final float ROW_DP = 44f;
    private static final float SHADOW_DP = 14f;
    private static final float EDGE_DP = 8f;
    /** default distance above the bottom, so the tile clears the floating tab bar */
    private static final float ABOVE_NAV_DP = 72f;

    // the docked bar, as laid out in fragment_video_detail.xml
    private static final float BAR_VIDEO_LEFT_DP = 12f;
    private static final float BAR_VIDEO_TOP_DP = 7f;
    private static final float BAR_VIDEO_WIDTH_DP = 96f;

    private final SharedPreferences prefs;
    private final float d;
    private final View card;
    private final View thumb;
    private final View meta;
    private final View buttons;
    private final View channel;
    private final View queue;
    private final CutoutCardDrawable drawable;

    private final FrameLayout.LayoutParams barCard;
    private final RelativeLayout.LayoutParams barThumb;
    private final RelativeLayout.LayoutParams barMeta;
    private final RelativeLayout.LayoutParams barButtons;
    private final int[] barThumbPadding;
    private final int[] barMetaPadding;
    private final int[] barButtonsPadding;

    private boolean tile;
    private float widthDp;
    private boolean right;
    private float yFraction;
    /** live position of the tile's card; NaN until first placed */
    private float x = Float.NaN;
    private float y = Float.NaN;
    /** pinch progress while still docked */
    private float barPinch = 1f;
    /** a finger is moving or resizing the tile: don't pull it back inside the edges yet */
    private boolean interacting;
    @Nullable
    private ValueAnimator settling;

    MiniPlayerTile(@NonNull final SharedPreferences prefs, @NonNull final View card,
                   @NonNull final View thumb, @NonNull final View meta,
                   @NonNull final View buttons, @NonNull final View channel,
                   @NonNull final View queue, @NonNull final CutoutCardDrawable drawable) {
        this.prefs = prefs;
        this.d = card.getResources().getDisplayMetrics().density;
        this.card = card;
        this.thumb = thumb;
        this.meta = meta;
        this.buttons = buttons;
        this.channel = channel;
        this.queue = queue;
        this.drawable = drawable;
        barCard = new FrameLayout.LayoutParams((FrameLayout.LayoutParams) card.getLayoutParams());
        barThumb = new RelativeLayout.LayoutParams(
                (RelativeLayout.LayoutParams) thumb.getLayoutParams());
        barMeta = new RelativeLayout.LayoutParams(
                (RelativeLayout.LayoutParams) meta.getLayoutParams());
        barButtons = new RelativeLayout.LayoutParams(
                (RelativeLayout.LayoutParams) buttons.getLayoutParams());
        barThumbPadding = padding(thumb);
        barMetaPadding = padding(meta);
        barButtonsPadding = padding(buttons);

        tile = prefs.getBoolean(PREF_TILE, true);
        widthDp = prefs.getFloat(PREF_WIDTH, DEFAULT_DP);
        right = prefs.getBoolean(PREF_RIGHT, true);
        yFraction = prefs.getFloat(PREF_Y, -1f);
    }

    boolean isTile() {
        return tile;
    }

    // ---------------------------------------------------------------- geometry

    private float videoWidthPx() {
        return widthDp * d;
    }

    private float videoHeightPx() {
        return videoWidthPx() * 9f / 16f;
    }

    private float cardWidth() {
        return videoWidthPx() + 2 * PAD_DP * d;
    }

    private float cardHeight() {
        return PAD_DP * d + videoHeightPx() + ROW_DP * d;
    }

    /** Where the video should sit inside the sheet once collapsed, in px. */
    float videoLeft() {
        return tile ? (SHADOW_DP + PAD_DP) * d : BAR_VIDEO_LEFT_DP * d;
    }

    float videoTop() {
        return tile ? (SHADOW_DP + PAD_DP) * d : BAR_VIDEO_TOP_DP * d;
    }

    float videoWidth() {
        return tile ? videoWidthPx() : BAR_VIDEO_WIDTH_DP * d;
    }

    /** The largest tile video width the screen allows, in dp. */
    private float maxDp(@NonNull final View parent) {
        final float byWidth = (parent.getWidth() * MAX_WIDTH_SHARE) / d - 2 * PAD_DP;
        final float byHeight =
                ((parent.getHeight() * MAX_HEIGHT_SHARE) / d - PAD_DP - ROW_DP) * 16f / 9f;
        return Math.max(MIN_DP, Math.min(MAX_DP, Math.min(byWidth, byHeight)));
    }

    /** minX, maxX, minY, maxY of the tile card's top left, kept clear of the system bars. */
    @NonNull
    private float[] bounds(@NonNull final View parent) {
        int left = 0;
        int top = 0;
        int rightInset = 0;
        int bottom = 0;
        final WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(parent);
        if (insets != null) {
            final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            final int[] loc = new int[2];
            parent.getLocationInWindow(loc);
            final View root = parent.getRootView();
            left = Math.max(0, bars.left - loc[0]);
            top = Math.max(0, bars.top - loc[1]);
            rightInset = Math.max(0, loc[0] + parent.getWidth() - (root.getWidth() - bars.right));
            bottom = Math.max(0, loc[1] + parent.getHeight()
                    - (root.getHeight() - bars.bottom));
        }
        final float e = EDGE_DP * d;
        final float minX = left + e;
        final float minY = top + e;
        final float maxX = Math.max(minX, parent.getWidth() - rightInset - cardWidth() - e);
        final float maxY = Math.max(minY, parent.getHeight() - bottom - cardHeight() - e);
        return new float[] {minX, maxX, minY, maxY};
    }

    private void placeIfNeeded(@NonNull final View parent) {
        if (!Float.isNaN(x)) {
            return;
        }
        final float[] b = bounds(parent);
        x = right ? b[1] : b[0];
        y = yFraction < 0
                ? Math.max(b[2], b[3] - ABOVE_NAV_DP * d)
                : b[2] + yFraction * (b[3] - b[2]);
    }

    /**
     * The sheet translation that puts the collapsed card where the tile is; zero for the bar.
     */
    @NonNull
    float[] collapsedTranslation(@NonNull final View sheet, final int peekHeight) {
        final View parent = (View) sheet.getParent();
        if (!tile || parent == null || parent.getWidth() == 0) {
            return new float[] {0f, 0f};
        }
        placeIfNeeded(parent);
        if (settling == null && !interacting) {
            // keep it on screen, e.g. after a rotation or a resize
            final float[] b = bounds(parent);
            x = clamp(x, b[0], b[1]);
            y = clamp(y, b[2], b[3]);
        }
        final float s = SHADOW_DP * d;
        return new float[] {x - s, y - s - (parent.getHeight() - peekHeight)};
    }

    // ---------------------------------------------------------------- layout

    /** Lay the card out as the bar or as the tile at its current size. */
    void applyLayout() {
        if (tile) {
            final int p = Math.round(PAD_DP * d);
            final int w = Math.round(cardWidth());
            final int h = Math.round(cardHeight());
            final int row = Math.round(ROW_DP * d);
            final int s = Math.round(SHADOW_DP * d);
            final FrameLayout.LayoutParams c = new FrameLayout.LayoutParams(w, h);
            c.gravity = Gravity.TOP | Gravity.START;
            c.setMargins(s, s, 0, 0);
            card.setLayoutParams(c);

            final RelativeLayout.LayoutParams t =
                    new RelativeLayout.LayoutParams(w, Math.round(p + videoHeightPx()));
            t.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            t.addRule(RelativeLayout.ALIGN_PARENT_START);
            thumb.setLayoutParams(t);
            thumb.setPadding(0, 0, 0, 0);

            final RelativeLayout.LayoutParams b =
                    new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, row);
            b.addRule(RelativeLayout.BELOW, thumb.getId());
            b.addRule(RelativeLayout.ALIGN_PARENT_END);
            buttons.setLayoutParams(b);
            buttons.setPadding(0, 0, Math.round(2 * d), 0);

            final RelativeLayout.LayoutParams m =
                    new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, row);
            m.addRule(RelativeLayout.BELOW, thumb.getId());
            m.addRule(RelativeLayout.ALIGN_PARENT_START);
            m.addRule(RelativeLayout.START_OF, buttons.getId());
            meta.setLayoutParams(m);
            meta.setPadding(Math.round(12 * d), 0, 0, 0);

            channel.setVisibility(View.GONE);
            queue.setVisibility(View.GONE);
            drawable.setHole(new RectF(p, p, p + videoWidthPx(), p + videoHeightPx()), 12 * d);
        } else {
            card.setLayoutParams(new FrameLayout.LayoutParams(barCard));
            thumb.setLayoutParams(new RelativeLayout.LayoutParams(barThumb));
            meta.setLayoutParams(new RelativeLayout.LayoutParams(barMeta));
            buttons.setLayoutParams(new RelativeLayout.LayoutParams(barButtons));
            setPadding(thumb, barThumbPadding);
            setPadding(meta, barMetaPadding);
            setPadding(buttons, barButtonsPadding);
            channel.setVisibility(View.VISIBLE);
            queue.setVisibility(View.VISIBLE);
            drawable.setHole(new RectF(4 * d, 3 * d, (4 + BAR_VIDEO_WIDTH_DP) * d,
                    (3 + BAR_VIDEO_WIDTH_DP * 9 / 16) * d), 10 * d);
        }
    }

    // ---------------------------------------------------------------- gestures

    void dragBy(final float dx, final float dy, @NonNull final View sheet) {
        final View parent = (View) sheet.getParent();
        if (!tile || parent == null) {
            return;
        }
        cancelSettle();
        interacting = true;
        placeIfNeeded(parent);
        final float[] b = bounds(parent);
        // a little give past the edges, taken back when it settles
        final float give = 24 * d;
        x = clamp(x + dx, b[0] - give, b[1] + give);
        y = clamp(y + dy, b[2] - give, b[3] + give);
    }

    /**
     * Pinch on the mini player.
     *
     * @return whether the layout changed (the tile was resized, or the bar popped out)
     */
    boolean scaleBy(final float factor, @NonNull final View sheet) {
        final View parent = (View) sheet.getParent();
        if (parent == null || parent.getWidth() == 0) {
            return false;
        }
        cancelSettle();
        interacting = true;
        if (!tile) {
            barPinch *= factor;
            if (barPinch < 1.2f) {
                return false;
            }
            // pop the bar out into the smallest tile, where the bar's video was
            barPinch = 1f;
            tile = true;
            widthDp = MIN_DP;
            final float[] b = bounds(parent);
            x = b[0];
            y = b[3];
            return true;
        }
        final float oldW = cardWidth();
        final float oldH = cardHeight();
        final float max = maxDp(parent);
        // rubber band a little past the limits while pinching
        widthDp = clamp(widthDp * factor, MIN_DP * 0.7f, max * 1.08f);
        placeIfNeeded(parent);
        // grow around the tile's centre
        x -= (cardWidth() - oldW) / 2f;
        y -= (cardHeight() - oldH) / 2f;
        return true;
    }

    /** @return whether the mode changed (the tile was pinched small enough to dock) */
    boolean endPinch(@NonNull final View sheet) {
        barPinch = 1f;
        interacting = false;
        final View parent = (View) sheet.getParent();
        if (!tile || parent == null) {
            return false;
        }
        if (widthDp < MIN_DP * 0.85f) {
            tile = false;
            widthDp = MIN_DP;
            save();
            return true;
        }
        widthDp = clamp(widthDp, MIN_DP, maxDp(parent));
        save();
        return false;
    }

    /**
     * Spring the tile to the nearest side, inside the screen, and remember where it went.
     *
     * @param onFrame called on every animation frame to move the sheet
     */
    void settle(@NonNull final View sheet, @NonNull final Runnable onFrame) {
        interacting = false;
        final View parent = (View) sheet.getParent();
        if (!tile || parent == null) {
            return;
        }
        cancelSettle();
        placeIfNeeded(parent);
        final float[] b = bounds(parent);
        right = x + cardWidth() / 2f > parent.getWidth() / 2f;
        final float toX = right ? b[1] : b[0];
        final float toY = clamp(y, b[2], b[3]);
        yFraction = b[3] > b[2] ? (toY - b[2]) / (b[3] - b[2]) : 1f;
        save();

        final float fromX = x;
        final float fromY = y;
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(420);
        a.setInterpolator(new FloatingBar.SpringInterpolator(0.7f));
        a.addUpdateListener(anim -> {
            final float f = (float) anim.getAnimatedValue();
            x = fromX + (toX - fromX) * f;
            y = fromY + (toY - fromY) * f;
            onFrame.run();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(final android.animation.Animator animation) {
                if (settling == a) {
                    settling = null;
                }
            }
        });
        settling = a;
        a.start();
    }

    void cancelSettle() {
        if (settling != null) {
            final ValueAnimator a = settling;
            settling = null;
            a.cancel();
        }
    }

    private void save() {
        prefs.edit()
                .putBoolean(PREF_TILE, tile)
                .putFloat(PREF_WIDTH, widthDp)
                .putBoolean(PREF_RIGHT, right)
                .putFloat(PREF_Y, yFraction)
                .apply();
    }

    // ---------------------------------------------------------------- helpers

    private static float clamp(final float v, final float min, final float max) {
        return Math.max(min, Math.min(max, v));
    }

    @NonNull
    private static int[] padding(@NonNull final View v) {
        return new int[] {v.getPaddingLeft(), v.getPaddingTop(),
                v.getPaddingRight(), v.getPaddingBottom()};
    }

    private static void setPadding(@NonNull final View v, @NonNull final int[] p) {
        v.setPadding(p[0], p[1], p[2], p[3]);
    }
}
