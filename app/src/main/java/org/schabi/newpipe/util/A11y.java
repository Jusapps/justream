package org.schabi.newpipe.util;

import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import org.schabi.newpipe.R;

/** Keeps the spoken label of icon-only buttons in step with the icon they show. */
public final class A11y {
    private A11y() { }

    /**
     * Show a play, pause or replay icon and give the button the matching label.
     *
     * @param button the play/pause button
     * @param icon   R.drawable.ic_play_arrow, ic_pause or ic_replay
     */
    public static void setPlayPauseIcon(@NonNull final ImageView button, @DrawableRes final int icon) {
        final Object shown = button.getTag(R.id.playt_last_title);
        // shown in the rounded PlaYt style; the label below still keys off the logical icon
        button.setImageResource(icon == R.drawable.ic_pause ? R.drawable.playt_np_pause
                : icon == R.drawable.ic_play_arrow ? R.drawable.playt_np_play : icon);
        if (shown != null && !shown.equals(icon) && button.isShown()) {
            // the icon changed while visible: pop it in so the state change reads clearly
            button.setScaleX(0.8f);
            button.setScaleY(0.8f);
            button.animate().scaleX(1f).scaleY(1f).setDuration(380)
                    .setInterpolator(new FloatingBar.SpringInterpolator(0.6f)).start();
        }
        button.setTag(R.id.playt_last_title, icon);
        final int label;
        if (icon == R.drawable.ic_pause) {
            label = R.string.a11y_pause;
        } else if (icon == R.drawable.ic_replay) {
            label = R.string.a11y_replay;
        } else {
            label = R.string.a11y_play;
        }
        button.setContentDescription(button.getContext().getString(label));
    }
}
