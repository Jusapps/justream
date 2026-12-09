package org.schabi.newpipe.util;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.R;

/**
 * The "depth" layer of the PlaYt design: floating translucent pill bars with a hairline edge
 * and a soft shadow, springy feedback on selection and press, and light haptics.
 */
public final class FloatingBar {
    private FloatingBar() { }

    /** A damped spring: overshoots a little and settles, like iOS spring animations. */
    public static final class SpringInterpolator implements Interpolator {
        private final float bounciness;

        /** @param bounciness 0.3 (stiff) to 0.7 (bouncy) */
        public SpringInterpolator(final float bounciness) {
            this.bounciness = bounciness;
        }

        @Override
        public float getInterpolation(final float x) {
            return (float) (Math.pow(2, -10 * x)
                    * Math.sin((x - bounciness / 4) * (2 * Math.PI) / bounciness) + 1);
        }
    }

    /**
     * Turn a TabLayout into a floating pill: translucent surface, hairline edge, soft shadow,
     * a capsule behind the selected icon, and a spring + haptic on selection.
     *
     * @param tabLayout the bar to style
     * @param heightPx  the bar's height, used for the fully rounded ends
     */
    public static void stylePill(@NonNull final TabLayout tabLayout, final int heightPx) {
        final Context ctx = tabLayout.getContext();
        final float density = ctx.getResources().getDisplayMetrics().density;
        final boolean light = ThemeHelper.isLightThemeSelected(ctx);

        final MaterialShapeDrawable pill = new MaterialShapeDrawable(
                ShapeAppearanceModel.builder()
                        .setAllCornerSizes(Math.min(heightPx / 2f, 22 * density)).build());
        final int surface = ThemeHelper.resolveColorFromAttr(ctx,
                com.google.android.material.R.attr.colorSurfaceContainerHigh);
        // slightly see-through, so content scrolling underneath shows as a soft tint
        pill.setFillColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(surface, 0xFA)));
        // hairline edge separates the bar from content of a similar colour
        pill.setStroke(Math.max(1f, 0.5f * density), light
                ? Color.argb(0x14, 0, 0, 0) : Color.argb(0x1F, 255, 255, 255));
        tabLayout.setBackground(pill);
        tabLayout.setElevation(10 * density);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // a wide, faint shadow reads as depth without a hard edge
            tabLayout.setOutlineAmbientShadowColor(Color.argb(light ? 0x30 : 0x60, 0, 0, 0));
            tabLayout.setOutlineSpotShadowColor(Color.argb(light ? 0x40 : 0x80, 0, 0, 0));
        }
        tabLayout.setClipToOutline(true);
        tabLayout.setPadding(Math.round(6 * density), 0, Math.round(6 * density), 0);

        final int selectedColor = ThemeHelper.resolveColorFromAttr(ctx,
                androidx.appcompat.R.attr.colorPrimary);
        final int normalColor = ThemeHelper.resolveColorFromAttr(ctx,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        tabLayout.setTabIconTint(new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{selectedColor, normalColor}));
        tabLayout.setSelectedTabIndicator(R.drawable.playt_nav_pill_indicator);
        tabLayout.setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_STRETCH);
        tabLayout.setTabIndicatorFullWidth(false);
        tabLayout.setSelectedTabIndicatorColor(ColorUtils.setAlphaComponent(selectedColor, 0x38));
        tabLayout.setTabRippleColor(null);

        if (tabLayout.getTag(R.id.playt_spring_listener) == null) {
            final TabLayout.OnTabSelectedListener listener = new TabLayout.OnTabSelectedListener() {
                @Override
                public void onTabSelected(final TabLayout.Tab tab) {
                    springPop(tab.view);
                    tab.view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }

                @Override
                public void onTabUnselected(final TabLayout.Tab tab) { }

                @Override
                public void onTabReselected(final TabLayout.Tab tab) {
                    springPop(tab.view);
                }
            };
            tabLayout.addOnTabSelectedListener(listener);
            tabLayout.setTag(R.id.playt_spring_listener, listener);
        }
    }

    /** Undo {@link #stylePill} when the bar goes back to being a plain strip. */
    public static void removeSpring(@NonNull final TabLayout tabLayout) {
        final Object listener = tabLayout.getTag(R.id.playt_spring_listener);
        if (listener instanceof TabLayout.OnTabSelectedListener) {
            tabLayout.removeOnTabSelectedListener((TabLayout.OnTabSelectedListener) listener);
            tabLayout.setTag(R.id.playt_spring_listener, null);
        }
    }

    /** A quick dip-and-bounce, used when something is selected. */
    public static void springPop(@NonNull final View view) {
        view.animate().cancel();
        view.setScaleX(0.82f);
        view.setScaleY(0.82f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(520)
                .setInterpolator(new SpringInterpolator(0.45f)).start();
    }

    /**
     * Make a tappable view dip slightly while pressed and spring back on release.
     * The listener never consumes touches, so clicks, long presses and scrolling still work.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressFeedback(@NonNull final View view) {
        final Interpolator release = new SpringInterpolator(0.5f);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120)
                            .setInterpolator(null).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(420)
                            .setInterpolator(release).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }
}
