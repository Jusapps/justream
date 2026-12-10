package org.schabi.newpipe.ui.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.DimenRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.ThemeHelper;

/**
 * Backgrounds for views built in code, made only from the theme and the tokens in
 * {@code res/values/tokens_playt.xml}. Components ask for a role ("floating", "card",
 * "selected") instead of carrying their own colours and sizes.
 */
public final class Surfaces {
    private Surfaces() { }

    // ---- reading tokens ----

    public static boolean isLight(@NonNull final Context ctx) {
        return ThemeHelper.isLightThemeSelected(ctx);
    }

    @ColorInt
    public static int attr(@NonNull final Context ctx, @AttrRes final int attr) {
        return ThemeHelper.resolveColorFromAttr(ctx, attr);
    }

    public static int px(@NonNull final Context ctx, @DimenRes final int dimen) {
        return ctx.getResources().getDimensionPixelSize(dimen);
    }

    public static float radius(@NonNull final Context ctx, @DimenRes final int dimen) {
        return ctx.getResources().getDimension(dimen);
    }

    @ColorInt
    private static int byTheme(@NonNull final Context ctx, @ColorRes final int light,
                               @ColorRes final int dark) {
        return ContextCompat.getColor(ctx, isLight(ctx) ? light : dark);
    }

    @ColorInt
    private static int withAlpha(@NonNull final Context ctx, @ColorInt final int color,
                                 final int alphaToken) {
        return ColorUtils.setAlphaComponent(color, ctx.getResources().getInteger(alphaToken));
    }

    // ---- colour roles ----

    /** The accent: selected tabs, highlights. */
    @ColorInt
    public static int accent(@NonNull final Context ctx) {
        return attr(ctx, androidx.appcompat.R.attr.colorPrimary);
    }

    /** Icons and labels that are not selected. */
    @ColorInt
    public static int quiet(@NonNull final Context ctx) {
        return attr(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant);
    }

    /** Accent when selected, quiet otherwise: for tab icons and labels. */
    @NonNull
    public static ColorStateList navTint(@NonNull final Context ctx) {
        return new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{accent(ctx), quiet(ctx)});
    }

    /** Dims the page behind a panel or menu. */
    @ColorInt
    public static int scrim(@NonNull final Context ctx) {
        return byTheme(ctx, R.color.playt_scrim_light, R.color.playt_scrim_dark);
    }

    /** Shadow under raised cards such as the mini player. */
    @ColorInt
    public static int cardShadow(@NonNull final Context ctx) {
        return byTheme(ctx, R.color.playt_card_shadow_light, R.color.playt_card_shadow_dark);
    }

    /** Hairline width: half a dp, but never thinner than a pixel. */
    public static float hairline(@NonNull final Context ctx) {
        return Math.max(1f, ctx.getResources().getDimension(R.dimen.playt_hairline));
    }

    // ---- surfaces ----

    /**
     * Floating bar: a raised, barely see-through surface with a hairline edge and a soft,
     * wide shadow, so it reads as hovering over whatever scrolls beneath it.
     */
    public static void applyFloating(@NonNull final View view, final float radiusPx) {
        final Context ctx = view.getContext();
        final MaterialShapeDrawable bg = shape(radiusPx);
        bg.setFillColor(ColorStateList.valueOf(withAlpha(ctx,
                attr(ctx, com.google.android.material.R.attr.colorSurfaceContainerHigh),
                R.integer.playt_alpha_floating_fill)));
        bg.setStroke(hairline(ctx),
                byTheme(ctx, R.color.playt_hairline_light, R.color.playt_hairline_dark));
        view.setBackground(bg);
        view.setElevation(ctx.getResources().getDimension(R.dimen.playt_elevation_floating));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setOutlineAmbientShadowColor(byTheme(ctx,
                    R.color.playt_shadow_ambient_light, R.color.playt_shadow_ambient_dark));
            view.setOutlineSpotShadowColor(byTheme(ctx,
                    R.color.playt_shadow_spot_light, R.color.playt_shadow_spot_dark));
        }
    }

    /** Raised card, e.g. the main menu. */
    @NonNull
    public static MaterialShapeDrawable card(@NonNull final Context ctx, final float radiusPx) {
        final MaterialShapeDrawable bg = shape(radiusPx);
        bg.setFillColor(ColorStateList.valueOf(
                attr(ctx, com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        return bg;
    }

    /** Tinted tile behind the selected item of a bar. */
    @NonNull
    public static Drawable selectedTile(@NonNull final Context ctx) {
        final GradientDrawable tile = new GradientDrawable();
        tile.setCornerRadius(radius(ctx, R.dimen.playt_radius_m));
        tile.setColor(withAlpha(ctx, accent(ctx), R.integer.playt_alpha_selected_tile));
        return tile;
    }

    /** Laid over a selected list row: the accent, faint enough to keep it readable. */
    @NonNull
    public static Drawable selectionOverlay(@NonNull final Context ctx) {
        return new ColorDrawable(withAlpha(ctx, attr(ctx, android.R.attr.colorAccent),
                R.integer.playt_alpha_selection));
    }

    /** Clips a view (and its picture) to rounded corners. */
    public static void roundCorners(@NonNull final View view, final float radiusPx) {
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(final View v, final Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radiusPx);
            }
        });
        view.setClipToOutline(true);
    }

    @NonNull
    private static MaterialShapeDrawable shape(final float radiusPx) {
        return new MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(radiusPx).build());
    }

    /** dp to pixels, for the few one-off sizes that are not tokens. */
    public static int dp(@NonNull final Resources res, final float dp) {
        return Math.round(dp * res.getDisplayMetrics().density);
    }
}
