package org.schabi.newpipe.util;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;

/** Motion for the View-based screens: springs, press feedback, list and title entrances. */
public final class Motion {
    private Motion() { }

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
     * Let a list's items cascade in (fade + rise, one after another) whenever items arrive in
     * an empty list, e.g. on first load or after a refresh.
     */
    public static void cascadeOnLoad(@NonNull final RecyclerView list,
                                     @NonNull final RecyclerView.Adapter<?> adapter) {
        list.setLayoutAnimation(AnimationUtils.loadLayoutAnimation(
                list.getContext(), R.anim.playt_list_cascade));
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            // a header and a footer may be present even in an "empty" list
            private int lastCount = adapter.getItemCount();

            private void check() {
                final int count = adapter.getItemCount();
                if (lastCount <= 2 && count > 2) {
                    list.scheduleLayoutAnimation();
                }
                lastCount = count;
            }

            @Override
            public void onChanged() {
                check();
            }

            @Override
            public void onItemRangeInserted(final int positionStart, final int itemCount) {
                check();
            }

            @Override
            public void onItemRangeRemoved(final int positionStart, final int itemCount) {
                lastCount = adapter.getItemCount();
            }
        });
    }

    /** Slide-and-fade the toolbar title in when it changes to a new text. */
    public static void animateTitle(@Nullable final Toolbar toolbar,
                                    @Nullable final CharSequence title) {
        if (toolbar == null || title == null) {
            return;
        }
        final Object last = toolbar.getTag(R.id.playt_last_title);
        if (title.toString().equals(last)) {
            return;
        }
        toolbar.setTag(R.id.playt_last_title, title.toString());
        final TextView titleView = findText(toolbar, title);
        if (titleView == null) {
            return;
        }
        final float rise = 10 * toolbar.getResources().getDisplayMetrics().density;
        titleView.animate().cancel();
        titleView.setAlpha(0f);
        titleView.setTranslationY(rise);
        titleView.animate().alpha(1f).translationY(0f).setDuration(420)
                .setInterpolator(new SpringInterpolator(0.55f)).start();
    }

    @Nullable
    private static TextView findText(final ViewGroup group, final CharSequence text) {
        for (int i = 0; i < group.getChildCount(); i++) {
            final View child = group.getChildAt(i);
            if (child instanceof TextView
                    && text.toString().contentEquals(((TextView) child).getText())) {
                return (TextView) child;
            }
        }
        return null;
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
