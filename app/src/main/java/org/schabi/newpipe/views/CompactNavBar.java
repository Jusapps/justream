package org.schabi.newpipe.views;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.google.android.material.behavior.HideBottomViewOnScrollBehavior;
import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.R;
import org.schabi.newpipe.ui.theme.GlassHalo;
import org.schabi.newpipe.ui.theme.Surfaces;
import org.schabi.newpipe.util.Motion;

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
                Motion.springPop(item);
            }
        }
    };

    public CompactNavBar(@NonNull final Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        selectedColor = Surfaces.accent(context);
        normalColor = Surfaces.quiet(context);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        final int pad = Surfaces.px(context, R.dimen.pill_padding);
        setPadding(pad, pad, pad, pad);
        setClipToPadding(false);
        Surfaces.applyFloating(this, Surfaces.radius(context, R.dimen.pill_radius));
    }

    /**
     * Add a bar to the bottom of {@code parent}, centred, mirroring {@code source}; the source
     * tab layout is hidden. With {@code hideOnScroll} the bar slides away while a list scrolls
     * down and comes back when it scrolls up.
     */
    @NonNull
    public static CompactNavBar attachTo(@NonNull final CoordinatorLayout parent,
                                         @NonNull final TabLayout source,
                                         final boolean hideOnScroll) {
        source.setVisibility(GONE);
        final CompactNavBar bar = new CompactNavBar(parent.getContext());
        bar.setId(R.id.compact_nav_bar);
        final CoordinatorLayout.LayoutParams lp = new CoordinatorLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = Surfaces.px(parent.getContext(), R.dimen.pill_gap);
        if (hideOnScroll) {
            lp.setBehavior(new HideBottomViewOnScrollBehavior<View>());
        }
        parent.addView(bar, lp);
        bar.bindTo(source);
        return bar;
    }

    /**
     * The bar floats over the pages, so the pages fill the screen down to the bottom edge and
     * nothing stays empty when the bar slides away. Each page's list instead gets room at its
     * end (scrolling content, not a fixed gap), so its last item can scroll clear of the bar.
     */
    public static void makeRoomInPages(@NonNull final ViewGroup pager) {
        makeRoomInPages(pager, 0);
    }

    /** As {@link #makeRoomInPages(ViewGroup)}, plus {@code top} room for a floating top bar. */
    public static void makeRoomInPages(@NonNull final ViewGroup pager, final int top) {
        final int room = Surfaces.px(pager.getContext(), R.dimen.pill_item_height)
                + 2 * Surfaces.px(pager.getContext(), R.dimen.pill_padding)
                + Surfaces.px(pager.getContext(), R.dimen.pill_gap);
        pager.setOnHierarchyChangeListener(new OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(final View parent, final View page) {
                addRoom(page, top, room);
            }

            @Override
            public void onChildViewRemoved(final View parent, final View child) { }
        });
        for (int i = 0; i < pager.getChildCount(); i++) {
            addRoom(pager.getChildAt(i), top, room);
        }
    }

    private static void addRoom(@NonNull final View page, final int top, final int room) {
        final View list = firstScrollable(page);
        if (list != null && list.getTag(R.id.compact_nav_bar) == null) {
            list.setTag(R.id.compact_nav_bar, Boolean.TRUE);
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop() + top,
                    list.getPaddingRight(), list.getPaddingBottom() + room);
            ((ViewGroup) list).setClipToPadding(false);
        }
    }

    @Nullable
    private static View firstScrollable(@NonNull final View root) {
        final java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            final View v = queue.poll();
            final boolean sideways = v instanceof RecyclerView
                    && ((RecyclerView) v).getLayoutManager() != null
                    && ((RecyclerView) v).getLayoutManager().canScrollHorizontally();
            if (!sideways && (v instanceof RecyclerView || v instanceof NestedScrollView
                    || v instanceof ScrollView)) {
                return v;
            }
            if (v instanceof ViewGroup) {
                final ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    queue.add(g.getChildAt(i));
                }
            }
        }
        return null;
    }

    /** Frosted depth band around the bar, showing {@code content} (what's behind it). */
    public void addHalo(@NonNull final View content) {
        final ViewGroup parent = (ViewGroup) getParent();
        GlassHalo.attach(parent, parent.indexOfChild(this), content, this,
                Surfaces.radius(getContext(), R.dimen.pill_radius));
    }

    /** Bring the bar back if it was scrolled away, e.g. after switching pages. */
    @SuppressWarnings("unchecked")
    public void slideIn() {
        if (getLayoutParams() instanceof CoordinatorLayout.LayoutParams
                && ((CoordinatorLayout.LayoutParams) getLayoutParams()).getBehavior()
                instanceof HideBottomViewOnScrollBehavior) {
            ((HideBottomViewOnScrollBehavior<View>) ((CoordinatorLayout.LayoutParams)
                    getLayoutParams()).getBehavior()).slideUp(this);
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
        item.setMinimumWidth(Surfaces.px(ctx, R.dimen.pill_item_min_width));
        item.setPadding(dp(16), 0, dp(16), 0);
        final LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                Surfaces.px(ctx, R.dimen.pill_item_height));
        item.setLayoutParams(lp);

        final ImageView icon = new ImageView(ctx);
        final Drawable drawable = tab != null && tab.getIcon() != null
                ? tab.getIcon().getConstantState().newDrawable().mutate() : null;
        icon.setImageDrawable(drawable);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(icon, new LayoutParams(dp(20), dp(20)));

        final TextView label = new TextView(ctx);
        final CharSequence name = tab != null ? tab.getContentDescription() : null;
        label.setText(name);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setMaxWidth(dp(150));
        org.schabi.newpipe.ui.theme.TypeScale.style(label, R.dimen.type_s, 600);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        final LayoutParams labelLp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT);
        labelLp.setMarginStart(dp(6));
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
        Motion.attachPressFeedback(item);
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
                    .setInterpolator(new Motion.SpringInterpolator(0.6f));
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
                Motion.springPop(icon);
            }
            item.setPadding(dp(selected ? 14 : 16), 0, dp(selected ? 18 : 16), 0);
            item.setBackground(selected ? Surfaces.selectedTile(getContext()) : null);
        }
    }

    private int dp(final float value) {
        return Math.round(value * density);
    }
}
