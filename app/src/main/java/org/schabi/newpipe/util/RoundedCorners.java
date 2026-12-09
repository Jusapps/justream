package org.schabi.newpipe.util;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;

/** Clips a view (usually a thumbnail) to rounded corners, as in the Clean design. */
public final class RoundedCorners {
    /** Corner radius used for video and playlist thumbnails. */
    public static final float THUMBNAIL_RADIUS_DP = 10f;

    private RoundedCorners() { }

    public static void thumbnail(@NonNull final View view) {
        apply(view, THUMBNAIL_RADIUS_DP);
    }

    public static void apply(@NonNull final View view, final float radiusDp) {
        final float radius = radiusDp * view.getResources().getDisplayMetrics().density;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(final View v, final Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }
}
