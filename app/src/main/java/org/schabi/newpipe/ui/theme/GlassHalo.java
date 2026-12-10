package org.schabi.newpipe.ui.theme;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import org.schabi.newpipe.R;

/**
 * A frosted band just outside a floating element (a bar, the search pill, the mini player,
 * the menu card). Inside the band the content behind is blurred and lightly tinted with the
 * page surface, fading back to normal outward: the element looks lifted, yet part of the page.
 *
 * <p>Put it in a parent above the content and below the element (see {@link #attach}). It
 * fills that parent but draws only around the element, never under it, and takes no touches.
 * It redraws only when the content behind changes or the element moves.</p>
 *
 * <p>Android 12+ blurs the real content on the GPU; older versions get the tint alone.</p>
 */
@SuppressLint("ViewConstructor")
public final class GlassHalo extends View {
    /** Share of the band that is at full strength, then the soft fade (also a share). */
    static final float SOLID = 0.5f;
    static final float FEATHER = 0.35f;
    private final View source;
    private final View target;
    private final float radius;
    private final int band;
    private final int blur;
    private final int[] insets = new int[4];
    private boolean enabled = true;

    private final RectF inner = new RectF();
    private final RectF outer = new RectF();
    private final int[] meLoc = new int[2];
    private final int[] targetLoc = new int[2];
    private final int[] sourceLoc = new int[2];
    private final float[] last = new float[]{Float.NaN, 0, 0, 0, 0};

    private final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable
    private Object contentNode; // RenderNode, typed loosely to load on old Android
    @Nullable
    private Object maskNode;

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        if (needsRedraw()) {
            invalidate();
        }
        return true;
    };

    private GlassHalo(@NonNull final Context context, @NonNull final View source,
                      @NonNull final View target, final float radius) {
        super(context);
        this.source = source;
        this.target = target;
        this.radius = radius;
        band = Surfaces.px(context, R.dimen.halo_width);
        blur = Surfaces.px(context, R.dimen.halo_blur);
        frost.setColor(ColorUtils.setAlphaComponent(
                Surfaces.attr(context, com.google.android.material.R.attr.colorSurface),
                context.getResources().getInteger(R.integer.alpha_halo_frost)));
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        solid.setColor(Color.BLACK);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
    }

    /**
     * Add a halo around {@code target}, showing {@code source} blurred.
     *
     * @param parent   where the halo goes: above {@code source}, below {@code target}
     * @param index    child index in {@code parent}, i.e. just before the target (or its
     *                 ancestor) in drawing order
     * @param source   the content behind the target; must not contain the halo
     * @param target   the floating element
     * @param radiusPx the target's corner radius
     */
    @NonNull
    public static GlassHalo attach(@NonNull final ViewGroup parent, final int index,
                                   @NonNull final View source, @NonNull final View target,
                                   final float radiusPx) {
        final GlassHalo halo = new GlassHalo(parent.getContext(), source, target, radiusPx);
        parent.addView(halo, Math.max(0, Math.min(index, parent.getChildCount())),
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        return halo;
    }

    /** When the target's visible shape is smaller than the view (e.g. a pill in a toolbar). */
    public void setTargetInsets(final int left, final int top, final int right,
                                final int bottom) {
        insets[0] = left;
        insets[1] = top;
        insets[2] = right;
        insets[3] = bottom;
        invalidate();
    }

    public void setHaloEnabled(final boolean on) {
        if (enabled != on) {
            enabled = on;
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDraw);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(preDraw);
        super.onDetachedFromWindow();
    }

    /** Opacity of the target as the user sees it (its own alpha and its ancestors'). */
    private float shownAlpha() {
        if (!target.isAttachedToWindow() || !target.isShown()) {
            return 0f;
        }
        float a = target.getAlpha();
        ViewParent p = target.getParent();
        while (p instanceof View && p != getParent()) {
            a *= ((View) p).getAlpha();
            p = p.getParent();
        }
        return a;
    }

    private boolean locate() {
        getLocationInWindow(meLoc);
        target.getLocationInWindow(targetLoc);
        final float l = targetLoc[0] - meLoc[0] + insets[0];
        final float t = targetLoc[1] - meLoc[1] + insets[1];
        inner.set(l, t, l + target.getWidth() * target.getScaleX() - insets[0] - insets[2],
                t + target.getHeight() * target.getScaleY() - insets[1] - insets[3]);
        outer.set(inner);
        outer.inset(-band, -band);
        return inner.width() > 0 && inner.height() > 0;
    }

    private boolean needsRedraw() {
        if (!enabled) {
            return false;
        }
        final boolean placed = locate();
        final float a = shownAlpha();
        final boolean moved = last[0] != inner.left || last[1] != inner.top
                || last[2] != inner.right || last[3] != inner.bottom || last[4] != a;
        return placed && (moved || source.isDirty());
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        if (!enabled || !locate()) {
            return;
        }
        final float alpha = shownAlpha();
        last[0] = inner.left;
        last[1] = inner.top;
        last[2] = inner.right;
        last[3] = inner.bottom;
        last[4] = alpha;
        if (alpha < 0.02f) {
            return;
        }
        final int layer = canvas.saveLayerAlpha(outer, Math.round(255 * alpha));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
            drawFrosted(canvas);
        } else {
            drawTintOnly(canvas);
        }
        // only around the borders: never under the element itself
        canvas.drawRoundRect(inner, radius, radius, clear);
        canvas.restoreToCount(layer);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private void drawFrosted(@NonNull final Canvas canvas) {
        if (contentNode == null) {
            final RenderNode content = new RenderNode("haloContent");
            content.setRenderEffect(RenderEffect.createBlurEffect(blur, blur,
                    Shader.TileMode.CLAMP));
            contentNode = content;
            final RenderNode mask = new RenderNode("haloMask");
            final Paint dstIn = new Paint();
            dstIn.setBlendMode(BlendMode.DST_IN);
            mask.setUseCompositingLayer(true, dstIn);
            mask.setRenderEffect(RenderEffect.createBlurEffect(band * FEATHER, band * FEATHER,
                    Shader.TileMode.DECAL));
            maskNode = mask;
        }
        final RenderNode content = (RenderNode) contentNode;
        final RenderNode mask = (RenderNode) maskNode;
        final int l = Math.round(outer.left);
        final int t = Math.round(outer.top);
        final int w = Math.round(outer.width());
        final int h = Math.round(outer.height());

        // the content behind, as it is right now
        content.setPosition(l, t, l + w, t + h);
        final RecordingCanvas rc = content.beginRecording(w, h);
        source.getLocationInWindow(sourceLoc);
        rc.translate(sourceLoc[0] - meLoc[0] - l - source.getScrollX(),
                sourceLoc[1] - meLoc[1] - t - source.getScrollY());
        source.draw(rc);
        content.endRecording();

        // feathered shape: full strength at the element's edge, gone at the band's end
        mask.setPosition(l, t, l + w, t + h);
        final RecordingCanvas mc = mask.beginRecording(w, h);
        final float grow = band * SOLID;
        mc.drawRoundRect(inner.left - l - grow, inner.top - t - grow,
                inner.right - l + grow, inner.bottom - t + grow,
                radius + grow, radius + grow, solid);
        mask.endRecording();

        canvas.drawRenderNode(content);
        canvas.drawRect(outer, frost);
        canvas.drawRenderNode(mask);
    }

    /** No blur available: just the tint, fading outward in a few soft steps. */
    private void drawTintOnly(@NonNull final Canvas canvas) {
        final int steps = 6;
        final int base = frost.getAlpha();
        final RectF r = new RectF();
        for (int i = steps; i >= 1; i--) {
            final float grow = band * i / (float) steps;
            r.set(inner);
            r.inset(-grow, -grow);
            frost.setAlpha(Math.round(base / (float) steps));
            canvas.drawRoundRect(r, radius + grow, radius + grow, frost);
        }
        frost.setAlpha(base);
    }
}
