package org.schabi.newpipe.views;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A rounded card with a rounded window cut out of it, so whatever is drawn underneath (the
 * mini player's video) shows through the window.
 */
public class CutoutCardDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final RectF hole;
    private final float holeRadius;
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
        this.hole = hole;
        this.holeRadius = holeRadius;
    }

    @Override
    protected void onBoundsChange(@NonNull final Rect bounds) {
        super.onBoundsChange(bounds);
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
