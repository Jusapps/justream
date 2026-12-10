package org.schabi.newpipe.views;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.FloatingBar;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The app menu as a card that grows down out of the top search field, over a blurred and dimmed
 * page. It replaces the side drawer on the home screen but shows the drawer's own items and
 * hands taps back to it, so every destination behaves exactly as before.
 */
public final class MenuPanel {
    /** A service the user can switch to. */
    public static final class ServiceChoice {
        final int id;
        final String name;
        final Drawable icon;
        final boolean selected;

        public ServiceChoice(final int id, final String name, final Drawable icon,
                             final boolean selected) {
            this.id = id;
            this.name = name;
            this.icon = icon;
            this.selected = selected;
        }
    }

    private static final float BLUR_RADIUS = 28f;
    private static final int OPEN_MS = 420;
    private static final int CLOSE_MS = 220;

    private final Activity activity;
    private final View blurTarget;
    private final View anchor;
    private final float density;

    @Nullable
    private FrameLayout overlay;
    private boolean closing;

    /**
     * @param activity   the activity to show the panel in
     * @param blurTarget the view holding the page, which is blurred behind the panel
     * @param anchor     the top bar the card grows out of
     */
    public MenuPanel(@NonNull final Activity activity, @NonNull final View blurTarget,
                     @NonNull final View anchor) {
        this.activity = activity;
        this.blurTarget = blurTarget;
        this.anchor = anchor;
        this.density = activity.getResources().getDisplayMetrics().density;
    }

    public boolean isShowing() {
        return overlay != null;
    }

    /**
     * Open the panel.
     *
     * @param menu          the drawer's menu; visible items of the given groups are shown
     * @param tileGroup     group shown as tiles (destinations)
     * @param rowGroup      group shown as rows (settings, about)
     * @param services      services to switch between (hidden when there is only one)
     * @param searchHint    text of the search row at the top
     * @param onItem        called with the tapped menu item, after the panel closes
     * @param onService     called with the chosen service id, after the panel closes
     * @param onSearch      called when the search row is tapped, after the panel closes
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public void show(@NonNull final Menu menu, final int tileGroup, final int rowGroup,
                     @NonNull final List<ServiceChoice> services,
                     @NonNull final CharSequence searchHint,
                     @NonNull final Consumer<MenuItem> onItem,
                     @NonNull final Consumer<Integer> onService,
                     @NonNull final Runnable onSearch) {
        if (overlay != null) {
            return;
        }
        final ViewGroup content = activity.findViewById(android.R.id.content);
        overlay = (FrameLayout) LayoutInflater.from(activity)
                .inflate(R.layout.playt_menu_panel, content, false);
        final View scrim = overlay.findViewById(R.id.panelScrim);
        scrim.setBackgroundColor(scrimColor(ThemeHelper.isLightThemeSelected(activity)));
        final LinearLayout card = overlay.findViewById(R.id.panelCard);

        // card: raised rounded surface
        final MaterialShapeDrawable bg = new MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(dp(26)).build());
        bg.setFillColor(ColorStateList.valueOf(ThemeHelper.resolveColorFromAttr(activity,
                com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);

        // the card starts exactly where the search field is
        final int[] anchorPos = new int[2];
        final int[] contentPos = new int[2];
        anchor.getLocationInWindow(anchorPos);
        content.getLocationInWindow(contentPos);
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        lp.topMargin = anchorPos[1] - contentPos[1] + dp(5);
        card.setLayoutParams(lp);

        final TextView search = overlay.findViewById(R.id.panelSearch);
        search.setText(searchHint);
        search.setOnClickListener(v -> dismiss(onSearch));
        overlay.findViewById(R.id.panelClose).setOnClickListener(v -> dismiss(null));
        scrim.setOnClickListener(v -> dismiss(null));

        buildServices(overlay.findViewById(R.id.panelServices), services, onService);
        final LinearLayout lastRow =
                buildTiles(overlay.findViewById(R.id.panelTiles), menu, tileGroup, onItem);
        final LinearLayout footer = overlay.findViewById(R.id.panelRows);
        final LinearLayout corner = cornerInLastRow(lastRow);
        if (corner != null) {
            // room left in the last row of tiles: the icons go there, no extra row
            footer.setVisibility(View.GONE);
            buildRows(corner, menu, rowGroup, onItem);
        } else {
            buildRows(footer, menu, rowGroup, onItem);
        }

        content.addView(overlay);
        anchor.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        animateOpen(scrim, card);
    }

    /** Close the panel, then run the action, if any. */
    public void dismiss(@Nullable final Runnable after) {
        if (overlay == null || closing) {
            return;
        }
        closing = true;
        final FrameLayout closingOverlay = overlay;
        final View scrim = closingOverlay.findViewById(R.id.panelScrim);
        final View card = closingOverlay.findViewById(R.id.panelCard);
        final int full = card.getHeight();
        final ValueAnimator a = ValueAnimator.ofFloat(1f, 0f).setDuration(CLOSE_MS);
        a.addUpdateListener(v -> apply(scrim, card, (float) v.getAnimatedValue(), full));
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(final Animator animation) {
                setBlur(0f);
                ((ViewGroup) closingOverlay.getParent()).removeView(closingOverlay);
                overlay = null;
                closing = false;
                if (after != null) {
                    after.run();
                }
            }
        });
        a.start();
    }

    private void animateOpen(final View scrim, final View card) {
        card.setAlpha(0f);
        card.post(() -> {
            final int full = card.getHeight();
            apply(scrim, card, 0f, full);
            final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f).setDuration(OPEN_MS);
            a.setInterpolator(new FloatingBar.SpringInterpolator(0.7f));
            a.addUpdateListener(v -> apply(scrim, card, (float) v.getAnimatedValue(), full));
            a.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(final Animator animation) {
                    final ViewGroup.LayoutParams lp = card.getLayoutParams();
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    card.setLayoutParams(lp);
                }
            });
            a.start();
        });
    }

    /**
     * Progress f: 0 = folded into the search field, 1 = fully open. The card's real height
     * grows, so the contents are revealed rather than stretched.
     */
    private void apply(final View scrim, final View card, final float f, final int fullHeight) {
        final float clamped = Math.max(0f, Math.min(1f, f));
        final int start = Math.max(1, anchor.getHeight() - dp(10));
        scrim.setAlpha(clamped);
        card.setAlpha(Math.min(1f, clamped * 4f));
        final ViewGroup.LayoutParams lp = card.getLayoutParams();
        lp.height = Math.max(start, Math.round(start + (fullHeight - start) * f));
        card.setLayoutParams(lp);
        // the destinations fade in a little after the card starts growing
        final View inner = ((ViewGroup) card).getChildAt(1);
        if (inner != null) {
            inner.setAlpha(Math.max(0f, (clamped - 0.3f) / 0.7f));
        }
        setBlur(BLUR_RADIUS * clamped);
    }

    private void setBlur(final float radius) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            blurTarget.setRenderEffect(radius < 0.5f ? null
                    : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        }
    }

    private void buildServices(final LinearLayout row, final List<ServiceChoice> services,
                               final Consumer<Integer> onService) {
        if (services.size() < 2) {
            ((View) row.getParent()).setVisibility(View.GONE);
            return;
        }
        final int primary = ThemeHelper.resolveColorFromAttr(activity,
                androidx.appcompat.R.attr.colorPrimary);
        for (final ServiceChoice s : services) {
            final TextView chip = (TextView) LayoutInflater.from(activity)
                    .inflate(R.layout.playt_menu_service_chip, row, false);
            chip.setText(s.name);
            if (s.icon != null) {
                final Drawable icon = s.icon.mutate();
                // brand logos can be dark; tint them like the label so they always show
                icon.setTint(s.selected ? primary : ThemeHelper.resolveColorFromAttr(activity,
                        com.google.android.material.R.attr.colorOnSurface));
                icon.setBounds(0, 0, dp(18), dp(18));
                chip.setCompoundDrawablesRelative(icon, null, null, null);
            }
            chip.setSelected(s.selected);
            if (s.selected) {
                chip.setTextColor(primary);
                chip.setBackgroundResource(R.drawable.playt_squircle_accent);
            }
            chip.setOnClickListener(v -> dismiss(s.selected ? null : () -> onService.accept(s.id)));
            row.addView(chip);
        }
    }

    private static final int COLUMNS = 4;

    @Nullable
    private LinearLayout buildTiles(final LinearLayout container, final Menu menu,
                                    final int group, final Consumer<MenuItem> onItem) {
        final List<MenuItem> items = visibleItems(menu, group);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                final LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = i == 0 ? 0 : dp(8);
                container.addView(row, rlp);
            }
            final MenuItem item = items.get(i);
            final View tile = LayoutInflater.from(activity)
                    .inflate(R.layout.playt_menu_tile, row, false);
            final ImageView icon = tile.findViewById(R.id.tileIcon);
            icon.setImageDrawable(iconOf(item));
            // the tile shows the short name; the full one is read out and shown on long press
            final CharSequence shortTitle = item.getTitleCondensed() != null
                    ? item.getTitleCondensed() : item.getTitle();
            ((TextView) tile.findViewById(R.id.tileLabel)).setText(shortTitle);
            tile.setContentDescription(item.getTitle());
            if (!item.getTitle().toString().contentEquals(shortTitle)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tile.setTooltipText(item.getTitle());
            }
            FloatingBar.attachPressFeedback(tile);
            tile.setOnClickListener(v -> dismiss(() -> onItem.accept(item)));
            row.addView(tile);
        }
        // keep the last row's tiles the same width as the others
        if (row != null) {
            for (int k = row.getChildCount(); k < COLUMNS; k++) {
                final View spacer = new View(activity);
                final LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                slp.setMarginStart(dp(4));
                slp.setMarginEnd(dp(4));
                spacer.setTag(SPACER);
                row.addView(spacer, slp);
            }
        }
        return row;
    }

    private static final String SPACER = "spacer";

    /**
     * When the last row of tiles has at least two empty cells, swap them for a corner the round
     * icons can sit in, bottom right.
     */
    @Nullable
    private LinearLayout cornerInLastRow(@Nullable final LinearLayout row) {
        if (row == null) {
            return null;
        }
        int empty = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (SPACER.equals(row.getChildAt(i).getTag())) {
                empty++;
            }
        }
        if (empty < 2) {
            return null;
        }
        for (int i = row.getChildCount() - 1; i >= 0; i--) {
            if (SPACER.equals(row.getChildAt(i).getTag())) {
                row.removeViewAt(i);
            }
        }
        final LinearLayout corner = new LinearLayout(activity);
        corner.setOrientation(LinearLayout.HORIZONTAL);
        corner.setGravity(android.view.Gravity.END | android.view.Gravity.BOTTOM);
        final LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, empty);
        lp.setMarginEnd(dp(4));
        row.addView(corner, lp);
        return corner;
    }

    /** Settings and about: small round icons in the card's bottom right corner. */
    private void buildRows(final LinearLayout container, final Menu menu, final int group,
                           final Consumer<MenuItem> onItem) {
        final int tint = ThemeHelper.resolveColorFromAttr(activity,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        for (final MenuItem item : visibleItems(menu, group)) {
            final android.widget.ImageButton button = new android.widget.ImageButton(activity);
            button.setBackgroundResource(R.drawable.playt_menu_round_bg);
            button.setImageDrawable(iconOf(item));
            button.setImageTintList(ColorStateList.valueOf(tint));
            button.setScaleType(ImageView.ScaleType.CENTER);
            button.setContentDescription(item.getTitle());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                button.setTooltipText(item.getTitle());
            }
            FloatingBar.attachPressFeedback(button);
            button.setOnClickListener(v -> dismiss(() -> onItem.accept(item)));
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
            lp.setMarginStart(dp(8));
            container.addView(button, lp);
        }
    }

    @Nullable
    private static Drawable iconOf(final MenuItem item) {
        final Drawable d = item.getIcon();
        if (d == null) {
            return null;
        }
        return d.getConstantState() != null
                ? d.getConstantState().newDrawable().mutate() : d;
    }

    private static List<MenuItem> visibleItems(final Menu menu, final int group) {
        final List<MenuItem> out = new ArrayList<>();
        for (int i = 0; i < menu.size(); i++) {
            final MenuItem item = menu.getItem(i);
            if (item.getGroupId() == group && item.isVisible()) {
                out.add(item);
            }
        }
        return out;
    }

    private int dp(final float v) {
        return Math.round(v * density);
    }

    /** Dim colour behind the card; a little lighter on light themes. */
    public static int scrimColor(final boolean light) {
        return light ? Color.argb(0x40, 0, 0, 0) : Color.argb(0x73, 0, 0, 0);
    }
}
