package org.schabi.newpipe.fragments;

import static android.widget.RelativeLayout.ABOVE;
import static android.widget.RelativeLayout.ALIGN_PARENT_TOP;
import static android.widget.RelativeLayout.BELOW;
import static com.google.android.material.tabs.TabLayout.INDICATOR_GRAVITY_BOTTOM;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.RelativeLayout;

import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.behavior.HideBottomViewOnScrollBehavior;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapterMenuWorkaround;
import androidx.preference.PreferenceManager;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.BaseFragment;
import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.FragmentMainBinding;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.fragments.list.search.SearchFragment;
import org.schabi.newpipe.settings.tabs.Tab;
import org.schabi.newpipe.settings.tabs.TabsManager;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.views.ScrollableTabLayout;

import java.util.ArrayList;
import java.util.List;

public class MainFragment extends BaseFragment
        implements TabLayout.OnTabSelectedListener, BackPressable {
    private FragmentMainBinding binding;
    private SelectedTabsPagerAdapter pagerAdapter;
    private boolean closeToolbarFilterOnIdle = false;

    private final List<Tab> tabsList = new ArrayList<>();
    private TabsManager tabsManager;

    private boolean hasTabsChanged = false;
    private SharedPreferences prefs;
    private boolean mainTabsPositionBottom;
    private String mainTabsPositionKey;


    /*//////////////////////////////////////////////////////////////////////////
    // Fragment's LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        tabsManager = TabsManager.getManager(activity);
        tabsManager.setSavedTabsListener(() -> {
            if (DEBUG) {
                Log.d(TAG, "TabsManager.SavedTabsChangeListener: "
                        + "onTabsChanged called, isResumed = " + isResumed());
            }
            if (isResumed()) {
                setupTabs();
            } else {
                hasTabsChanged = true;
            }
        });

        prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        mainTabsPositionKey = getString(R.string.main_tabs_position_key);
        mainTabsPositionBottom = prefs.getBoolean(mainTabsPositionKey, true);

    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_main, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        binding = FragmentMainBinding.bind(rootView);

        binding.mainTabLayout.setupWithViewPager(binding.pager);
        binding.mainTabLayout.addOnTabSelectedListener(this);
        binding.pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrollStateChanged(final int state) {
                if (state == ViewPager.SCROLL_STATE_IDLE && closeToolbarFilterOnIdle) {
                    closeToolbarFilterOnIdle = false;
                    closeToolbarFilterIfOpen();
                }
            }
        });
        binding.mainTabLayout.setTabRippleColor(binding.mainTabLayout.getTabRippleColor()
                .withAlpha(32));

        setupTabs();
        updateTabLayoutPosition();
    }

    @Override
    public void onResume() {
        super.onResume();

        if (hasTabsChanged) {
            setupTabs();
        }

        final boolean newMainTabsPosition = prefs.getBoolean(mainTabsPositionKey, true);
        if (mainTabsPositionBottom != newMainTabsPosition) {
            mainTabsPositionBottom = newMainTabsPosition;
            updateTabLayoutPosition();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        tabsManager.unsetSavedTabsListener();
        if (binding != null) {
            binding.pager.setAdapter(null);
            binding = null;
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        if (DEBUG) {
            Log.d(TAG, "onCreateOptionsMenu() called with: "
                    + "menu = [" + menu + "], inflater = [" + inflater + "]");
        }
        inflater.inflate(R.menu.menu_main_fragment, menu);

        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null) {
            supportActionBar.setDisplayHomeAsUpEnabled(false);
        }
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            try {
                final int selectedServiceId = ServiceHelper.getSelectedServiceId(activity);
                NavigationHelper.openSearchFragment(getFM(),
                        SearchFragment.getPersistedSearchServiceId(activity, selectedServiceId),
                        "");
            } catch (final Exception e) {
                ErrorUtil.showUiErrorSnackbar(this, "Opening search fragment", e);
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Tabs
    //////////////////////////////////////////////////////////////////////////*/

    private void setupTabs() {
        tabsList.clear();
        tabsList.addAll(tabsManager.getTabs());

        if (pagerAdapter == null || !pagerAdapter.sameTabs(tabsList)) {
            pagerAdapter = new SelectedTabsPagerAdapter(requireContext(),
                    getChildFragmentManager(), tabsList);
        }

        binding.pager.setAdapter(null);
        binding.pager.setOffscreenPageLimit(tabsList.size());
        binding.pager.setAdapter(pagerAdapter);

        updateTabsIconAndDescription();
        updateTitleForTab(binding.pager.getCurrentItem());

        hasTabsChanged = false;
    }

    private void updateTabsIconAndDescription() {
        for (int i = 0; i < tabsList.size(); i++) {
            final TabLayout.Tab tabToSet = binding.mainTabLayout.getTabAt(i);
            if (tabToSet != null) {
                final Tab tab = tabsList.get(i);
                tabToSet.setIcon(tab.getTabIconRes(requireContext()));
                tabToSet.setContentDescription(tab.getTabName(requireContext()));
            }
        }
    }

    private void updateTitleForTab(final int tabPosition) {
        setTitle(tabsList.get(tabPosition).getTabName(requireContext()));
    }

    private void updateTabLayoutPosition() {
        final ScrollableTabLayout tabLayout = binding.mainTabLayout;
        final ViewPager viewPager = binding.pager;
        final Context ctx = requireContext();
        final float density = getResources().getDisplayMetrics().density;

        // Move the bar to where it belongs: inside the page column at the top, or floating
        // over the pages (as a direct child of the coordinator) at the bottom.
        final ViewGroup oldParent = (ViewGroup) tabLayout.getParent();
        if (oldParent != null) {
            oldParent.removeView(tabLayout);
        }
        final RelativeLayout.LayoutParams pagerParams =
                (RelativeLayout.LayoutParams) viewPager.getLayoutParams();
        pagerParams.removeRule(BELOW);
        pagerParams.removeRule(ABOVE);

        final int selectedColor = ThemeHelper.resolveColorFromAttr(ctx, R.attr.colorPrimary);
        final int normalColor = ThemeHelper.resolveColorFromAttr(ctx,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        final ColorStateList iconTint = new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{selectedColor, normalColor});
        tabLayout.setTabIconTint(iconTint);

        if (mainTabsPositionBottom) {
            // Floating pill navigation bar (Material 3), hidden while scrolling down a list
            final int barHeight = Math.round(64 * density);
            final int sideMargin = Math.round(16 * density);
            final CoordinatorLayout.LayoutParams lp = new CoordinatorLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, barHeight);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.setMargins(sideMargin, 0, sideMargin, Math.round(12 * density));
            lp.setBehavior(new HideBottomViewOnScrollBehavior<ScrollableTabLayout>());
            binding.mainRoot.addView(tabLayout, lp);

            final MaterialShapeDrawable pill = new MaterialShapeDrawable(
                    ShapeAppearanceModel.builder().setAllCornerSizes(barHeight / 2f).build());
            pill.setFillColor(ColorStateList.valueOf(ThemeHelper.resolveColorFromAttr(ctx,
                    com.google.android.material.R.attr.colorSurfaceContainerHigh)));
            pill.initializeElevationOverlay(ctx);
            tabLayout.setBackground(pill);
            tabLayout.setElevation(6 * density);
            tabLayout.setClipToOutline(true);
            tabLayout.setPadding(Math.round(6 * density), 0, Math.round(6 * density), 0);

            tabLayout.setSelectedTabIndicator(R.drawable.playt_nav_pill_indicator);
            tabLayout.setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_STRETCH);
            tabLayout.setTabIndicatorFullWidth(false);
            tabLayout.setSelectedTabIndicatorColor(ColorUtils.setAlphaComponent(selectedColor, 0x33));
            tabLayout.setTabRippleColor(null);
        } else {
            // Classic strip under the toolbar
            final RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.addRule(ALIGN_PARENT_TOP);
            binding.mainContent.addView(tabLayout, 0, lp);
            pagerParams.addRule(BELOW, R.id.main_tab_layout);

            tabLayout.setBackgroundColor(ThemeHelper.resolveColorFromAttr(ctx,
                    com.google.android.material.R.attr.colorSurface));
            tabLayout.setElevation(0);
            tabLayout.setClipToOutline(false);
            tabLayout.setPadding(0, 0, 0, 0);
            tabLayout.setSelectedTabIndicator(R.drawable.playt_tab_underline);
            tabLayout.setSelectedTabIndicatorGravity(INDICATOR_GRAVITY_BOTTOM);
            tabLayout.setTabIndicatorFullWidth(true);
            tabLayout.setSelectedTabIndicatorColor(selectedColor);
            tabLayout.setTabRippleColor(ColorStateList.valueOf(selectedColor).withAlpha(32));
        }
        viewPager.setLayoutParams(pagerParams);
    }

    /** Bring the floating bar back, e.g. after switching pages while it was scrolled away. */
    @SuppressWarnings("unchecked")
    private void showFloatingTabBar() {
        if (binding == null) {
            return;
        }
        final ViewGroup.LayoutParams lp = binding.mainTabLayout.getLayoutParams();
        if (lp instanceof CoordinatorLayout.LayoutParams
                && ((CoordinatorLayout.LayoutParams) lp).getBehavior()
                instanceof HideBottomViewOnScrollBehavior) {
            ((HideBottomViewOnScrollBehavior<ScrollableTabLayout>)
                    ((CoordinatorLayout.LayoutParams) lp).getBehavior())
                    .slideUp(binding.mainTabLayout);
        }
    }

    @Override
    public void onTabSelected(final TabLayout.Tab selectedTab) {
        if (DEBUG) {
            Log.d(TAG, "onTabSelected() called with: selectedTab = [" + selectedTab + "]");
        }
        // a toolbar filter opened in another tab must not leak into the newly selected tab;
        // closing it is deferred until scrolling has settled to avoid dropping frames
        closeToolbarFilterOnIdle = true;
        updateTitleForTab(selectedTab.getPosition());
        showFloatingTabBar();
    }

    @Override
    public void onTabUnselected(final TabLayout.Tab tab) { }

    @Override
    public void onTabReselected(final TabLayout.Tab tab) {
        if (DEBUG) {
            Log.d(TAG, "onTabReselected() called with: tab = [" + tab + "]");
        }
        updateTitleForTab(tab.getPosition());
    }

    private void closeToolbarFilterIfOpen() {
        if (activity == null || activity.getSupportActionBar() == null
                || activity.getSupportActionBar().getCustomView() == null) {
            return;
        }
        for (final Fragment child : getChildFragmentManager().getFragments()) {
            if (child instanceof BackPressable) {
                ((BackPressable) child).onBackPressed();
            }
        }
    }

    @Override
    public boolean onBackPressed() {
        // delegate to the currently shown tab
        for (final Fragment child : getChildFragmentManager().getFragments()) {
            if (child instanceof BackPressable && child.isResumed()
                    && ((BackPressable) child).onBackPressed()) {
                return true;
            }
        }
        return false;
    }

    private static final class SelectedTabsPagerAdapter
            extends FragmentStatePagerAdapterMenuWorkaround {
        private final Context context;
        private final List<Tab> internalTabsList;

        private SelectedTabsPagerAdapter(final Context context,
                                         final FragmentManager fragmentManager,
                                         final List<Tab> tabsList) {
            super(fragmentManager, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT);
            this.context = context;
            this.internalTabsList = new ArrayList<>(tabsList);
        }

        @NonNull
        @Override
        public Fragment getItem(final int position) {
            final Tab tab = internalTabsList.get(position);

            final Fragment fragment;
            try {
                fragment = tab.getFragment(context);
            } catch (final ExtractionException e) {
                ErrorUtil.showUiErrorSnackbar(context, "Getting fragment item", e);
                return new BlankFragment();
            }

            if (fragment instanceof BaseFragment) {
                ((BaseFragment) fragment).useAsFrontPage(true);
            }

            return fragment;
        }

        @Override
        public int getItemPosition(@NonNull final Object object) {
            // Causes adapter to reload all Fragments when
            // notifyDataSetChanged is called
            return POSITION_NONE;
        }

        @Override
        public int getCount() {
            return internalTabsList.size();
        }

        public boolean sameTabs(final List<Tab> tabsToCompare) {
            return internalTabsList.equals(tabsToCompare);
        }
    }
}
