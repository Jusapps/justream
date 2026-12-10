package org.schabi.newpipe.views;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A rounded card with a rounded window cut out of it, so whatever is drawn underneath (the
 * mini player's video) shows through the window.
 */
public class CutoutCardDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final RectF hole;
    private float holeRadius;
    private boolean hasShadow;
    private final Path path = new Path();
    private final Path outlinePath = new Path();

    /**
     * @param color       card colour
     * @param strokeColor hairline edge colour
     * @param strokeWidth hairline width in px
     * @param radius      card corner radius in px
     * @param hole        window position inside the card, in px
     * @param holeRadius  window corner radius in px
     */
    public CutoutCardDrawable(final int color, final int strokeColor, final float strokeWidth,
                              final float radius, @NonNull final RectF hole,
                              final float holeRadius) {
        fill.setColor(color);
        stroke.setColor(strokeColor);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeWidth);
        this.radius = radius;
        this.hole = new RectF(hole);
        this.holeRadius = holeRadius;
    }

    /**
     * A soft shadow drawn just outside the card. It is never drawn under the card: the window
     * must show the video untouched (an elevation shadow would darken part of it).
     */
    public void setShadow(final float blurRadius, final float dy, final int color) {
        hasShadow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
        shadow.setColor(Color.BLACK);
        shadow.setShadowLayer(blurRadius, 0, dy, color);
        invalidateSelf();
    }

    /** Move or resize the window, in px relative to the card's top left. */
    public void setHole(@NonNull final RectF newHole, final float newRadius) {
        if (hole.equals(newHole) && holeRadius == newRadius) {
            return;
        }
        hole.set(newHole);
        holeRadius = newRadius;
        rebuild(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(@NonNull final Rect bounds) {
        super.onBoundsChange(bounds);
        rebuild(bounds);
    }

    private void rebuild(@NonNull final Rect bounds) {
        final RectF card = new RectF(bounds);
        outlinePath.reset();
        outlinePath.addRoundRect(card, radius, radius, Path.Direction.CW);
        path.reset();
        path.addRoundRect(card, radius, radius, Path.Direction.CW);
        final RectF h = new RectF(hole);
        h.offset(bounds.left, bounds.top);
        path.addRoundRect(h, holeRadius, holeRadius, Path.Direction.CCW);
        path.setFillType(Path.FillType.EVEN_ODD);
    }

    @Override
    public void draw(@NonNull final Canvas canvas) {
        if (hasShadow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            final int save = canvas.save();
            canvas.clipOutPath(outlinePath);
            canvas.drawPath(outlinePath, shadow);
            canvas.restoreToCount(save);
        }
        canvas.drawPath(path, fill);
        final float half = stroke.getStrokeWidth() / 2f;
        final RectF edge = new RectF(getBounds());
        edge.inset(half, half);
        canvas.drawRoundRect(edge, radius, radius, stroke);
    }

    @Override
    public void getOutline(@NonNull final Outline outline) {
        outline.setRoundRect(getBounds(), radius);
    }

    @Override
    public void setAlpha(final int alpha) {
        fill.setAlpha(alpha);
        stroke.setAlpha(alpha);
        shadow.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable final ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
