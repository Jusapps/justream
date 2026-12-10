package org.schabi.newpipe.ui.theme;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.schabi.newpipe.R;

import org.xmlpull.v1.XmlPullParser;

/**
 * The background of every dialog, pop-up menu and sheet: a rounded card, and around it a thin
 * frosted band where the screen behind shows through blurred, dimmed like the rest of the
 * screen and faintly tinted, fading out at the band's edge. The card looks lifted, yet part
 * of the page.
 *
 * <p>Used from XML ({@code <drawable class="...GlassCardDrawable$Dialog" />}) as the themes'
 * window and pop-up background, or built in code for a view. The card is inset by the margin
 * and the drawable reports that margin as padding, so content stays inside the card.</p>
 *
 * <p>The screen behind is captured once, when the card first draws (Android 8+); before that,
 * and on older versions, the band is the tint alone.</p>
 */
public class GlassCardDrawable extends android.graphics.drawable.Drawable {
    /** Downscale of the screen capture; blurring a small picture is fast and smooth. */
    private static final int SCALE = 8;
    private static final int BLUR_PASSES = 3;

    /** Dialogs (AlertDialog and dialog fragments): the screen behind is dimmed. */
    public static class Dialog extends GlassCardDrawable {
        public Dialog() {
            super(R.dimen.dialog_margin, R.dimen.radius_l, true, 0);
        }
    }

    /** Pop-up menus: nothing is dimmed, the band is narrower. */
    public static class Popup extends GlassCardDrawable {
        public Popup() {
            super(R.dimen.popup_margin, R.dimen.radius_m, false, R.dimen.space_xs);
        }
    }

    private final int marginRes;
    private final int radiusRes;
    private final boolean dims;
    private final int innerRes;
    private int inner;

    private float density = 1f;
    private int margin;
    private float radius;
    private int band;
    private int fill;
    private int stroke;
    private int dim;
    private int frost;
    private boolean themed;

    private final RectF card = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dstIn = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int alpha = 255;

    @Nullable
    private Bitmap behind;
    @Nullable
    private Bitmap mask;
    private boolean requested;
    private final int[] behindLoc = new int[2];
    private final int[] hostLoc = new int[2];
    private final int[] drawnLoc = new int[]{Integer.MIN_VALUE, 0};
    @Nullable
    private View watched;
    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        final View host = host();
        if (host != null && behind != null) {
            host.getLocationOnScreen(hostLoc);
            if (hostLoc[0] != drawnLoc[0] || hostLoc[1] != drawnLoc[1]) {
                invalidateSelf();
            }
        }
        return true;
    };

    protected GlassCardDrawable(final int marginRes, final int radiusRes, final boolean dims,
                                final int innerRes) {
        this.marginRes = marginRes;
        this.radiusRes = radiusRes;
        this.dims = dims;
        this.innerRes = innerRes;
        dstIn.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    /** For a view's background in code, e.g. a sheet. */
    @NonNull
    public static GlassCardDrawable forView(@NonNull final Context context, final int marginRes,
                                            final int radiusRes, final boolean dims) {
        final GlassCardDrawable d = new GlassCardDrawable(marginRes, radiusRes, dims, 0);
        d.load(context.getResources(), context.getTheme());
        return d;
    }

    // ------------------------------------------------------------------ inflation, theme

    @Override
    public void inflate(@NonNull final Resources r, @NonNull final XmlPullParser parser,
                        @NonNull final AttributeSet attrs,
                        @Nullable final Resources.Theme theme) {
        load(r, theme);
    }

    @Override
    public boolean canApplyTheme() {
        return !themed;
    }

    @Override
    public void applyTheme(@NonNull final Resources.Theme t) {
        load(t.getResources(), t);
    }

    private void load(@NonNull final Resources r, @Nullable final Resources.Theme theme) {
        density = r.getDisplayMetrics().density;
        margin = r.getDimensionPixelSize(marginRes);
        inner = innerRes != 0 ? r.getDimensionPixelSize(innerRes) : 0;
        radius = r.getDimension(radiusRes);
        band = Math.min(margin, r.getDimensionPixelSize(R.dimen.halo_width));
        if (theme == null) {
            fill = Color.DKGRAY;
            return;
        }
        themed = true;
        final TypedArray a = theme.obtainStyledAttributes(new int[]{
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                com.google.android.material.R.attr.colorSurface,
                android.R.attr.backgroundDimAmount,
                com.google.android.material.R.attr.colorOutlineVariant});
        fill = a.getColor(0, Color.DKGRAY);
        final int surface = a.getColor(1, Color.BLACK);
        final float dimAmount = dims ? a.getFloat(2, 0.32f) : 0f;
        final int outline = a.getColor(3, Color.GRAY);
        a.recycle();
        dim = Color.argb(Math.round(255 * dimAmount), 0, 0, 0);
        frost = ColorUtils.setAlphaComponent(surface,
                r.getInteger(R.integer.alpha_halo_frost));
        stroke = ColorUtils.setAlphaComponent(outline, 0x66);
        mask = null;
        invalidateSelf();
    }

    // ------------------------------------------------------------------ geometry

    @Override
    public boolean getPadding(@NonNull final Rect padding) {
        padding.set(margin, margin + inner, margin, margin + inner);
        return true;
    }

    @Override
    protected void onBoundsChange(@NonNull final Rect bounds) {
        super.onBoundsChange(bounds);
        mask = null;
    }

    @Override
    public void getOutline(@NonNull final Outline outline) {
        final Rect b = getBounds();
        outline.setRoundRect(b.left + margin, b.top + margin, b.right - margin,
                b.bottom - margin, radius);
        outline.setAlpha(1f);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(@NonNull final Canvas canvas) {
        final Rect b = getBounds();
        if (b.isEmpty()) {
            return;
        }
        card.set(b.left + margin, b.top + margin, b.right - margin, b.bottom - margin);
        if (!requested) {
            requested = true;
            capture();
        }

        if (band > 0) {
            final Bitmap m = mask(b);
            final int layer = canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha);
            final View host = host();
            if (behind != null && host != null) {
                host.getLocationOnScreen(hostLoc);
                drawnLoc[0] = hostLoc[0];
                drawnLoc[1] = hostLoc[1];
                canvas.save();
                // drawable point p is screen point hostLoc + p; the capture starts at behindLoc
                canvas.translate(behindLoc[0] - hostLoc[0], behindLoc[1] - hostLoc[1]);
                canvas.scale(SCALE, SCALE);
                paint.setColor(Color.BLACK);
                canvas.drawBitmap(behind, 0, 0, paint);
                canvas.restore();
                paint.setColor(dim);
                canvas.drawRect(b, paint);
            }
            paint.setColor(frost);
            canvas.drawRect(b, paint);
            canvas.drawBitmap(m, null, b, dstIn);
            canvas.restoreToCount(layer);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        paint.setAlpha(Math.round(Color.alpha(fill) * alpha / 255f));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, density * 0.5f));
        paint.setColor(stroke);
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Feathered shape of the band: solid at the card's edge, gone {@code band} past it. */
    @NonNull
    private Bitmap mask(@NonNull final Rect b) {
        if (mask != null) {
            return mask;
        }
        final int w = Math.max(1, b.width() / 4);
        final int h = Math.max(1, b.height() / 4);
        final Bitmap m = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        final Canvas c = new Canvas(m);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        final float feather = band * GlassHalo.FEATHER / 4f;
        if (feather > 0.5f) {
            p.setMaskFilter(new BlurMaskFilter(feather, BlurMaskFilter.Blur.NORMAL));
        }
        final float grow = band * GlassHalo.SOLID;
        c.drawRoundRect((margin - grow) / 4f, (margin - grow) / 4f,
                (b.width() - margin + grow) / 4f, (b.height() - margin + grow) / 4f,
                (radius + grow) / 4f, (radius + grow) / 4f, p);
        mask = m;
        return m;
    }

    // ------------------------------------------------------------------ what's behind

    @Nullable
    private View host() {
        final Callback cb = getCallback();
        return cb instanceof View ? (View) cb : null;
    }

    @Nullable
    private static Activity activity(@Nullable final Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /**
     * The activity a view shows over. A dialog window's decor view has its own context that
     * doesn't lead there, but the dialog's content views do.
     */
    @Nullable
    private static Activity activity(@NonNull final View view) {
        final Activity direct = activity(view.getContext());
        if (direct != null || !(view instanceof android.view.ViewGroup)) {
            return direct;
        }
        final android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            final Activity found = activity(group.getChildAt(i));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        final View host = host();
        final Activity activity = host != null ? activity(host) : null;
        if (activity == null || activity.getWindow() == null) {
            return;
        }
        final Window window = activity.getWindow();
        final View decor = window.getDecorView();
        if (decor.getWidth() == 0 || decor.getHeight() == 0) {
            return;
        }
        decor.getLocationOnScreen(behindLoc);
        final Bitmap shot = Bitmap.createBitmap(Math.max(1, decor.getWidth() / SCALE),
                Math.max(1, decor.getHeight() / SCALE), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(window, shot, result -> {
                if (result == PixelCopy.SUCCESS) {
                    blur(shot);
                    behind = shot;
                    watch(host);
                    invalidateSelf();
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (final IllegalArgumentException e) {
            // the window has no surface (yet): keep the tint alone
        }
    }

    /** Follow the host when it moves (a sheet being dragged), so the band stays aligned. */
    private void watch(@NonNull final View host) {
        if (watched != null) {
            return;
        }
        watched = host;
        host.getViewTreeObserver().addOnPreDrawListener(follow);
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull final View v) { }

            @Override
            public void onViewDetachedFromWindow(@NonNull final View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(follow);
                v.removeOnAttachStateChangeListener(this);
                behind = null;
                mask = null;
            }
        });
    }

    /** Box blur, a few passes (close to a gaussian), on the small capture. */
    private static void blur(@NonNull final Bitmap bitmap) {
        final int w = bitmap.getWidth();
        final int h = bitmap.getHeight();
        int[] src = new int[w * h];
        int[] tmp = new int[w * h];
        bitmap.getPixels(src, 0, w, 0, 0, w, h);
        final int r = 2;
        for (int pass = 0; pass < BLUR_PASSES; pass++) {
            boxPass(src, tmp, w, h, r, true);
            boxPass(tmp, src, w, h, r, false);
        }
        bitmap.setPixels(src, 0, w, 0, 0, w, h);
    }

    private static void boxPass(final int[] in, final int[] out, final int w, final int h,
                                final int r, final boolean horizontal) {
        final int lines = horizontal ? h : w;
        final int len = horizontal ? w : h;
        final int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int sr = 0;
            int sg = 0;
            int sb = 0;
            for (int i = -r; i <= r; i++) {
                final int c = in[index(line, clamp(i, len), w, horizontal)];
                sr += (c >> 16) & 0xff;
                sg += (c >> 8) & 0xff;
                sb += c & 0xff;
            }
            for (int i = 0; i < len; i++) {
                out[index(line, i, w, horizontal)] =
                        0xff000000 | (sr / div) << 16 | (sg / div) << 8 | (sb / div);
                final int add = in[index(line, clamp(i + r + 1, len), w, horizontal)];
                final int sub = in[index(line, clamp(i - r, len), w, horizontal)];
                sr += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                sg += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                sb += (add & 0xff) - (sub & 0xff);
            }
        }
    }

    private static int index(final int line, final int i, final int w, final boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    private static int clamp(final int i, final int len) {
        return i < 0 ? 0 : (i >= len ? len - 1 : i);
    }

    // ------------------------------------------------------------------ Drawable plumbing

    @Override
    public void setAlpha(final int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(@Nullable final ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
