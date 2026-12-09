package org.schabi.newpipe.util;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;

/** Small motion touches for the View-based screens. */
public final class Motion {
    private Motion() { }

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
                .setInterpolator(new FloatingBar.SpringInterpolator(0.55f)).start();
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
}
