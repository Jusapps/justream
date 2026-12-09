package org.schabi.newpipe.views;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.FloatingBar;
import org.schabi.newpipe.util.ThemeHelper;

/**
 * Compact floating navigation bar: only as wide as its items, centred. The selected item shows
 * its name beside the icon on a tinted tile; the others show just the icon.
 *
 * <p>It mirrors a (hidden) {@link TabLayout}, which stays the source of truth: taps select tabs
 * there, so paging, "tap again to scroll up" and tab changes all keep working.</p>
 */
public class CompactNavBar extends LinearLayout {
    private final float density;
    private final int selectedColor;
    private final int normalColor;
    private TabLayout source;

    private final TabLayout.OnTabSelectedListener listener = new TabLayout.OnTabSelectedListener() {
        @Override
        public void onTabSelected(final TabLayout.Tab tab) {
            showSelection(tab.getPosition(), true);
        }

        @Override
        public void onTabUnselected(final TabLayout.Tab tab) { }

        @Override
        public void onTabReselected(final TabLayout.Tab tab) {
            final View item = getChildAt(tab.getPosition());
            if (item != null) {
                FloatingBar.springPop(item);
            }
        }
    };

    public CompactNavBar(@NonNull final Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        selectedColor = ThemeHelper.resolveColorFromAttr(context,
                androidx.appcompat.R.attr.colorPrimary);
        normalColor = ThemeHelper.resolveColorFromAttr(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        final int pad = dp(6);
        setPadding(pad, pad, pad, pad);
        setClipToPadding(false);

        final boolean light = ThemeHelper.isLightThemeSelected(context);
        final MaterialShapeDrawable bg = new MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(dp(22)).build());
        final int surface = ThemeHelper.resolveColorFromAttr(context,
                com.google.android.material.R.attr.colorSurfaceContainerHigh);
        bg.setFillColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(surface, 0xFA)));
        bg.setStroke(Math.max(1f, 0.5f * density), light
                ? Color.argb(0x14, 0, 0, 0) : Color.argb(0x1F, 255, 255, 255));
        setBackground(bg);
        setElevation(dp(10));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            setOutlineAmbientShadowColor(Color.argb(light ? 0x30 : 0x60, 0, 0, 0));
            setOutlineSpotShadowColor(Color.argb(light ? 0x40 : 0x80, 0, 0, 0));
        }
    }

    /** Mirror the given tab layout. Call {@link #rebuild()} again when its tabs change. */
    public void bindTo(@NonNull final TabLayout tabLayout) {
        if (source != null) {
            source.removeOnTabSelectedListener(listener);
        }
        source = tabLayout;
        source.addOnTabSelectedListener(listener);
        rebuild();
    }

    public void unbind() {
        if (source != null) {
            source.removeOnTabSelectedListener(listener);
            source = null;
        }
    }

    public void rebuild() {
        removeAllViews();
        if (source == null) {
            return;
        }
        for (int i = 0; i < source.getTabCount(); i++) {
            addView(makeItem(i));
        }
        showSelection(Math.max(0, source.getSelectedTabPosition()), false);
    }

    private View makeItem(final int index) {
        final TabLayout.Tab tab = source.getTabAt(index);
        final Context ctx = getContext();

        final LinearLayout item = new LinearLayout(ctx);
        item.setOrientation(HORIZONTAL);
        item.setGravity(Gravity.CENTER);
        item.setMinimumWidth(dp(56));
        item.setPadding(dp(16), 0, dp(16), 0);
        final LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, dp(48));
        item.setLayoutParams(lp);

        final ImageView icon = new ImageView(ctx);
        final Drawable drawable = tab != null && tab.getIcon() != null
                ? tab.getIcon().getConstantState().newDrawable().mutate() : null;
        icon.setImageDrawable(drawable);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(icon, new LayoutParams(dp(24), dp(24)));

        final TextView label = new TextView(ctx);
        final CharSequence name = tab != null ? tab.getContentDescription() : null;
        label.setText(name);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setMaxWidth(dp(150));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setTypeface(ResourcesCompat.getFont(ctx, R.font.inter),
                android.graphics.Typeface.BOLD);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        final LayoutParams labelLp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT);
        labelLp.setMarginStart(dp(8));
        item.addView(label, labelLp);

        item.setContentDescription(name);
        item.setClickable(true);
        item.setFocusable(true);
        ViewCompat.setAccessibilityDelegate(item, new androidx.core.view.AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull final View host,
                    @NonNull final AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Tab");
                info.setSelected(host.isSelected());
            }
        });
        FloatingBar.attachPressFeedback(item);
        item.setOnClickListener(v -> {
            final TabLayout.Tab t = source == null ? null : source.getTabAt(index);
            if (t != null) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                t.select();
            }
        });
        return item;
    }

    private void showSelection(final int position, final boolean animate) {
        if (animate) {
            final TransitionSet t = new TransitionSet()
                    .addTransition(new Fade(Fade.OUT))
                    .addTransition(new ChangeBounds())
                    .addTransition(new Fade(Fade.IN))
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .setDuration(380)
                    .setInterpolator(new FloatingBar.SpringInterpolator(0.6f));
            if (getParent() instanceof android.view.ViewGroup) {
                // the bar itself changes width, so animate within the parent
                TransitionManager.beginDelayedTransition(
                        (android.view.ViewGroup) getParent(), t);
            }
        }
        for (int i = 0; i < getChildCount(); i++) {
            final LinearLayout item = (LinearLayout) getChildAt(i);
            final boolean selected = i == position;
            item.setSelected(selected);
            final ImageView icon = (ImageView) item.getChildAt(0);
            final TextView label = (TextView) item.getChildAt(1);
            final int color = selected ? selectedColor : normalColor;
            icon.setImageTintList(ColorStateList.valueOf(color));
            label.setTextColor(color);
            label.setVisibility(selected ? VISIBLE : GONE);
            if (selected && animate) {
                FloatingBar.springPop(icon);
            }
            item.setPadding(dp(selected ? 14 : 16), 0, dp(selected ? 18 : 16), 0);
            if (selected) {
                final GradientDrawable tile = new GradientDrawable();
                tile.setCornerRadius(dp(16));
                tile.setColor(ColorUtils.setAlphaComponent(selectedColor, 0x30));
                item.setBackground(tile);
            } else {
                item.setBackground(null);
            }
        }
    }

    private int dp(final float value) {
        return Math.round(value * density);
    }
}
