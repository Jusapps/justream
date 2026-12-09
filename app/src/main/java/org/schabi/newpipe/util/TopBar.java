package org.schabi.newpipe.util;

import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

import org.schabi.newpipe.R;

/**
 * Switches the shared top bar between the rounded search field (home and search pages) and a
 * plain title bar (everything else).
 */
public final class TopBar {
    private static final String PILL = "pill";
    private static final String PLAIN = "plain";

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
        final Toolbar toolbar = toolbar(activity);
        if (toolbar == null) {
            return;
        }
        if (!PILL.equals(toolbar.getTag(R.id.playt_top_bar_mode))) {
            toolbar.setTag(R.id.playt_top_bar_mode, PILL);
            toolbar.setBackground(ContextCompat.getDrawable(toolbar.getContext(),
                    R.drawable.playt_search_pill_bg));
            final int pad = Math.round(12 * toolbar.getResources().getDisplayMetrics().density);
            toolbar.setPadding(pad, 0, pad, 0);
            toolbar.setTitleTextAppearance(toolbar.getContext(),
                    R.style.TextAppearance_PlaYt_SearchPillHint);
        }
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setDisplayShowTitleEnabled(hint != null);
        }
        if (toolbar instanceof org.schabi.newpipe.views.PlaytToolbar) {
            ((org.schabi.newpipe.views.PlaytToolbar) toolbar).lockTitle(hint);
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

    /** Back to the plain title bar. */
    public static void plain(@Nullable final AppCompatActivity activity) {
        final Toolbar toolbar = toolbar(activity);
        if (toolbar == null || PLAIN.equals(toolbar.getTag(R.id.playt_top_bar_mode))) {
            return;
        }
        toolbar.setTag(R.id.playt_top_bar_mode, PLAIN);
        if (toolbar instanceof org.schabi.newpipe.views.PlaytToolbar) {
            ((org.schabi.newpipe.views.PlaytToolbar) toolbar).lockTitle(null);
        }
        toolbar.setBackgroundColor(ThemeHelper.resolveColorFromAttr(toolbar.getContext(),
                com.google.android.material.R.attr.colorSurface));
        toolbar.setPadding(0, 0, 0, 0);
        toolbar.setTitleTextAppearance(toolbar.getContext(),
                R.style.TextAppearance_PlaYt_ToolbarTitle);
        toolbar.setTitleTextColor(ThemeHelper.resolveColorFromAttr(toolbar.getContext(),
                com.google.android.material.R.attr.colorOnSurface));
        toolbar.setOnClickListener(null);
        toolbar.setClickable(false);
        toolbar.setContentDescription(null);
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
