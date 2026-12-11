package org.schabi.newpipe.util;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import org.schabi.newpipe.R;
import org.schabi.newpipe.ui.theme.GlassHalo;
import org.schabi.newpipe.ui.theme.Surfaces;

/**
 * Switches the shared top bar between the rounded search field (home and search pages) and a
 * plain title bar (everything else).
 */
public final class TopBar {
    private static final String PILL_COMPACT = "pill-compact";
    private static final String PILL_FULL = "pill-full";
    private static final String PLAIN = "plain";
    private static final double PHI = (1 + Math.sqrt(5)) / 2;
    /** Same length as the page transition it runs with (res/animator/fragment_*). */
    private static final long RESHAPE_MS = 400;

    private TopBar() { }

    /**
     * Show the top bar as a rounded search field.
     *
     * @param activity the activity owning the toolbar
     * @param hint     placeholder shown inside the field, or null to show nothing (when the
     *                 search page's own text box fills the field)
     * @param onClick  what tapping the field does, or null for nothing
     */
    public static void searchPill(@Nullable final AppCompatActivity activity,
                                  @Nullable final CharSequence hint,
                                  @Nullable final Runnable onClick) {
        searchPill(activity, hint, onClick, false);
    }

    /**
     * As {@link #searchPill(AppCompatActivity, CharSequence, Runnable)}.
     *
     * @param home the home screen: a compact pill (screen width / phi, centred, in proportion
     *             to the bottom bar) with the page running under it, which must then leave
     *             {@link #height} of room at the top of its lists. Otherwise (the search page)
     *             the pill spans the width and the page starts below it.
     */
    public static void searchPill(@Nullable final AppCompatActivity activity,
                                  @Nullable final CharSequence hint,
                                  @Nullable final Runnable onClick,
                                  final boolean home) {
        final Toolbar toolbar = toolbar(activity);
        if (toolbar == null) {
            return;
        }
        setPageTop(activity, home ? 0 : height(activity));
        final String mode = home ? PILL_COMPACT : PILL_FULL;
        if (!mode.equals(toolbar.getTag(R.id.top_bar_mode))) {
            toolbar.setTag(R.id.top_bar_mode, mode);
            shapePill(activity, toolbar, home);
            toolbar.setTitleTextAppearance(toolbar.getContext(),
                    R.style.TextAppearance_App_SearchPillHint);
        }
        halo(activity, toolbar).setHaloEnabled(true);
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setDisplayShowTitleEnabled(hint != null);
        }
        if (toolbar instanceof org.schabi.newpipe.views.AppToolbar) {
            ((org.schabi.newpipe.views.AppToolbar) toolbar).lockTitle(hint);
        } else if (hint != null) {
            toolbar.setTitle(hint);
        }
        if (onClick != null) {
            toolbar.setOnClickListener(v -> onClick.run());
            toolbar.setContentDescription(hint);
        } else {
            toolbar.setOnClickListener(null);
            toolbar.setClickable(false);
            toolbar.setContentDescription(null);
        }
    }

    /**
     * Start widening the home pill into the search field right away, on the tap, so the pill
     * grows while the search page fades in. Otherwise it stays compact until the search page
     * has been created, with the search controls squeezed into it, and then jumps wide.
     */
    public static void expandForSearch(@Nullable final AppCompatActivity activity) {
        final Toolbar toolbar = toolbar(activity);
        if (toolbar == null || !PILL_COMPACT.equals(toolbar.getTag(R.id.top_bar_mode))) {
            return;
        }
        toolbar.setTag(R.id.top_bar_mode, PILL_FULL);
        // the home hint would keep its room in the bar and push the search controls aside
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        shapePill(activity, toolbar, false);
    }

    /** Back to the plain title bar. */
    public static void plain(@Nullable final AppCompatActivity activity) {
        final Toolbar toolbar = toolbar(activity);
        if (toolbar == null || PLAIN.equals(toolbar.getTag(R.id.top_bar_mode))) {
            return;
        }
        toolbar.setTag(R.id.top_bar_mode, PLAIN);
        cancelReshape(toolbar);
        toolbar.setTag(R.id.top_bar_side, null);
        final int bar = actionBarSize(activity);
        setPageTop(activity, bar);
        setBarHeight(toolbar, bar);
        halo(activity, toolbar).setHaloEnabled(false);
        if (toolbar instanceof org.schabi.newpipe.views.AppToolbar) {
            ((org.schabi.newpipe.views.AppToolbar) toolbar).lockTitle(null);
        }
        toolbar.setBackgroundColor(ThemeHelper.resolveColorFromAttr(toolbar.getContext(),
                com.google.android.material.R.attr.colorSurface));
        toolbar.setPadding(0, 0, 0, 0);
        toolbar.setTitleTextAppearance(toolbar.getContext(),
                R.style.TextAppearance_App_ToolbarTitle);
        toolbar.setTitleTextColor(ThemeHelper.resolveColorFromAttr(toolbar.getContext(),
                com.google.android.material.R.attr.colorOnSurface));
        toolbar.setOnClickListener(null);
        toolbar.setClickable(false);
        toolbar.setContentDescription(null);
    }

    /** Height of the top bar holding the search pill: the room a page under it leaves. */
    public static int height(@NonNull final Context context) {
        return Surfaces.px(context, R.dimen.pill_height)
                + 2 * Surfaces.px(context, R.dimen.pill_gap_top);
    }

    /** The pill: one capsule shape with the bottom bars, inset in the top bar. */
    private static void shapePill(@NonNull final AppCompatActivity activity,
                                  @NonNull final Toolbar toolbar, final boolean compact) {
        final Context ctx = toolbar.getContext();
        final int screen = ctx.getResources().getDisplayMetrics().widthPixels;
        final int margin = Surfaces.px(ctx, R.dimen.pill_margin);
        final int side = compact
                ? Math.max(margin, (int) Math.round((screen - screen / PHI) / 2))
                : margin;
        final int gap = Surfaces.px(ctx, R.dimen.pill_gap_top);

        final GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(Surfaces.radius(ctx, R.dimen.pill_radius));
        pill.setColor(Surfaces.attr(ctx,
                com.google.android.material.R.attr.colorSurfaceContainerHigh));
        setBarHeight(toolbar, height(ctx));
        final GlassHalo halo = halo(activity, toolbar);

        // between the compact (home) and full (search) pill, grow or shrink the sides
        // instead of jumping; from a plain bar, or before the first layout, just set them
        cancelReshape(toolbar);
        final Object tag = toolbar.getTag(R.id.top_bar_side);
        final int from = tag instanceof Integer ? (Integer) tag : -1;
        if (from < 0 || from == side || !toolbar.isLaidOut()) {
            setSides(toolbar, pill, halo, side, gap);
            return;
        }
        final ValueAnimator reshape = ValueAnimator.ofInt(from, side);
        reshape.setDuration(RESHAPE_MS);
        reshape.setInterpolator(AnimationUtils.loadInterpolator(ctx,
                R.interpolator.emphasized_decel));
        reshape.addUpdateListener(a ->
                setSides(toolbar, pill, halo, (Integer) a.getAnimatedValue(), gap));
        toolbar.setTag(R.id.top_bar_anim, reshape);
        reshape.start();
    }

    private static void setSides(@NonNull final Toolbar toolbar,
                                 @NonNull final GradientDrawable pill,
                                 @NonNull final GlassHalo halo,
                                 final int side, final int gap) {
        final int inner = Surfaces.px(toolbar.getContext(), R.dimen.pill_padding);
        toolbar.setBackground(new InsetDrawable(pill, side, gap, side, gap));
        toolbar.setPadding(side + inner, gap, side + inner, gap);
        halo.setTargetInsets(side, gap, side, gap);
        toolbar.setTag(R.id.top_bar_side, side);
    }

    private static void cancelReshape(@NonNull final Toolbar toolbar) {
        final Object running = toolbar.getTag(R.id.top_bar_anim);
        if (running instanceof ValueAnimator) {
            ((ValueAnimator) running).cancel();
        }
        toolbar.setTag(R.id.top_bar_anim, null);
    }

    private static void setBarHeight(@NonNull final Toolbar toolbar, final int height) {
        toolbar.setMinimumHeight(height);
        final ViewGroup.LayoutParams lp = toolbar.getLayoutParams();
        if (lp != null && lp.height != height) {
            lp.height = height;
            toolbar.setLayoutParams(lp);
        }
    }

    private static int actionBarSize(@NonNull final Context context) {
        final TypedValue tv = new TypedValue();
        context.getTheme().resolveAttribute(androidx.appcompat.R.attr.actionBarSize, tv, true);
        return TypedValue.complexToDimensionPixelSize(tv.data,
                context.getResources().getDisplayMetrics());
    }

    /** Where the page starts: under the bar ({@code top} = its height) or behind it (0). */
    private static void setPageTop(@NonNull final AppCompatActivity activity, final int top) {
        final View page = activity.findViewById(R.id.fragment_holder);
        if (page == null
                || !(page.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        final ViewGroup.MarginLayoutParams lp =
                (ViewGroup.MarginLayoutParams) page.getLayoutParams();
        if (lp.topMargin != top) {
            lp.topMargin = top;
            page.setLayoutParams(lp);
        }
    }

    /** The frosted band around the pill, created once per toolbar. */
    @NonNull
    private static GlassHalo halo(@NonNull final AppCompatActivity activity,
                                  @NonNull final Toolbar toolbar) {
        final Object existing = toolbar.getTag(R.id.glass_halo);
        if (existing instanceof GlassHalo) {
            return (GlassHalo) existing;
        }
        final View bar = activity.findViewById(R.id.toolbar_layout);
        final View page = activity.findViewById(R.id.fragment_holder);
        final ViewGroup parent = (ViewGroup) bar.getParent();
        final GlassHalo halo = GlassHalo.attach(parent, parent.indexOfChild(bar), page,
                toolbar, Surfaces.radius(activity, R.dimen.pill_radius));
        toolbar.setTag(R.id.glass_halo, halo);
        return halo;
    }

    @Nullable
    private static Toolbar toolbar(@Nullable final AppCompatActivity activity) {
        if (activity == null) {
            return null;
        }
        final View v = activity.findViewById(R.id.toolbar);
        return v instanceof Toolbar ? (Toolbar) v : null;
    }
}
