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
import android.widget.RelativeLayout;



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
import org.schabi.newpipe.ui.theme.Surfaces;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.views.CompactNavBar;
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

    // fork: the pager puts back its saved page after setupTabs(); when the saved pages were for
    // other tabs (another service), start at the first tab instead
    @Override
    public void onViewStateRestored(@Nullable final Bundle savedInstanceState) {
        super.onViewStateRestored(savedInstanceState);
        if (pagerAdapter != null && pagerAdapter.droppedSavedPages) {
            pagerAdapter.droppedSavedPages = false;
            binding.pager.setCurrentItem(0, false);
            updateTitleForTab(0);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if (hasTabsChanged) {
            setupTabs();
        }

        showSearchPill();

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
        // the top bar itself is the search field
        final MenuItem searchItem = menu.findItem(R.id.action_search);
        if (searchItem != null) {
            searchItem.setVisible(false);
        }

        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null) {
            supportActionBar.setDisplayHomeAsUpEnabled(false);
        }
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            openSearch();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Tabs
    //////////////////////////////////////////////////////////////////////////*/

    private void setupTabs() {
        tabsList.clear();
        // fork: the add-ons service has its own pages (Discover, Categories, Settings)
        if (org.schabi.newpipe.addons.service.AddonService.isAddonService(
                org.schabi.newpipe.util.ServiceHelper.getSelectedServiceId(activity))) {
            tabsList.addAll(org.schabi.newpipe.settings.tabs.AddonTabs.all());
        } else {
            tabsList.addAll(tabsManager.getTabs());
        }

        if (pagerAdapter == null || !pagerAdapter.sameTabs(tabsList)) {
            pagerAdapter = new SelectedTabsPagerAdapter(requireContext(),
                    getChildFragmentManager(), tabsList);
        }

        binding.pager.setAdapter(null);
        binding.pager.setOffscreenPageLimit(tabsList.size());
        binding.pager.setAdapter(pagerAdapter);
        if (pagerAdapter.droppedSavedPages) { // fork: other tabs than before: start at the first
            binding.pager.setCurrentItem(0, false);
        }

        updateTabsIconAndDescription();
        updateTitleForTab(binding.pager.getCurrentItem());

        hasTabsChanged = false;
    }

    /** Compact floating bar shown instead of the tab strip when tabs are at the bottom. */
    @Nullable
    private CompactNavBar navBar;

    private void updateTabsIconAndDescription() {
        for (int i = 0; i < tabsList.size(); i++) {
            final TabLayout.Tab tabToSet = binding.mainTabLayout.getTabAt(i);
            if (tabToSet != null) {
                final Tab tab = tabsList.get(i);
                tabToSet.setIcon(tab.getTabIconRes(requireContext()));
                tabToSet.setContentDescription(tab.getTabName(requireContext()));
            }
        }
        if (navBar != null) {
            navBar.rebuild();
        }
    }

    private void updateTitleForTab(final int tabPosition) {
        // The page name lives in the bottom bar; the top bar is a search field.
        showSearchPill();
    }

    private void showSearchPill() {
        if (activity == null || !isAdded()) {
            return;
        }
        String serviceName = "";
        try {
            serviceName = org.schabi.newpipe.extractor.NewPipe.getService(
                    ServiceHelper.getSelectedServiceId(activity)).getServiceInfo().getName();
        } catch (final Exception ignored) {
            // fall back to a plain "Search"
        }
        final String hint = serviceName.isEmpty() ? getString(R.string.search)
                : getString(R.string.search_hint, serviceName);
        org.schabi.newpipe.util.TopBar.searchPill(activity, hint, this::openSearch, true);
    }

    private void openSearch() {
        try {
            final int selectedServiceId = ServiceHelper.getSelectedServiceId(activity);
            org.schabi.newpipe.util.TopBar.expandForSearch(activity);
            NavigationHelper.openSearchFragment(getFM(),
                    SearchFragment.getPersistedSearchServiceId(activity, selectedServiceId),
                    "");
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Opening search fragment", e);
        }
    }

    private void updateTabLayoutPosition() {
        final ScrollableTabLayout tabLayout = binding.mainTabLayout;
        final ViewPager viewPager = binding.pager;
        final Context ctx = requireContext();

        // the view may have been recreated: drop a bar that belonged to the old one
        if (navBar != null && navBar.getParent() != binding.mainRoot) {
            navBar.unbind();
            navBar = null;
        }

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

        final int selectedColor = Surfaces.accent(ctx);
        tabLayout.setTabIconTint(Surfaces.navTint(ctx));

        if (mainTabsPositionBottom) {
            // The strip stays (hidden) as the source of truth; a compact floating bar mirrors
            // it and hides while scrolling down a list.
            final RelativeLayout.LayoutParams hiddenLp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hiddenLp.addRule(ALIGN_PARENT_TOP);
            binding.mainContent.addView(tabLayout, 0, hiddenLp);
            if (navBar == null) {
                navBar = CompactNavBar.attachTo(binding.mainRoot, tabLayout, true);
                CompactNavBar.makeRoomInPages(binding.pager,
                        org.schabi.newpipe.util.TopBar.height(requireContext()));
                navBar.addHalo(binding.pager);
            } else {
                tabLayout.setVisibility(View.GONE);
                navBar.bindTo(tabLayout);
            }
        } else {
            // Classic strip under the toolbar
            if (navBar != null) {
                navBar.unbind();
                binding.mainRoot.removeView(navBar);
                navBar = null;
            }
            tabLayout.setVisibility(View.VISIBLE);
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
            tabLayout.setSelectedTabIndicator(R.drawable.tab_underline);
            tabLayout.setSelectedTabIndicatorGravity(INDICATOR_GRAVITY_BOTTOM);
            tabLayout.setTabIndicatorFullWidth(true);
            tabLayout.setSelectedTabIndicatorColor(selectedColor);
            tabLayout.setTabRippleColor(ColorStateList.valueOf(selectedColor).withAlpha(32));
        }
        viewPager.setLayoutParams(pagerParams);
    }

    /** Bring the floating bar back, e.g. after switching pages while it was scrolled away. */
    private void showFloatingTabBar() {
        if (navBar != null) {
            navBar.slideIn();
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
        private final FragmentManager fragmentManager; // fork
        private static final String TABS_KEY = "tab_ids"; // fork
        boolean droppedSavedPages = false; // fork

        private SelectedTabsPagerAdapter(final Context context,
                                         final FragmentManager fragmentManager,
                                         final List<Tab> tabsList) {
            super(fragmentManager, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT);
            this.context = context;
            this.fragmentManager = fragmentManager;
            this.internalTabsList = new ArrayList<>(tabsList);
        }

        // fork: pages are saved by position only. When the tabs changed meanwhile (the add-ons
        // service has its own), the saved pages belong to other tabs: drop them, don't show them.
        private String tabsKey() {
            final StringBuilder key = new StringBuilder();
            for (final Tab tab : internalTabsList) {
                key.append(tab.getTabId()).append(',');
            }
            return key.toString();
        }

        @Override
        public android.os.Parcelable saveState() {
            final android.os.Parcelable state = super.saveState();
            final android.os.Bundle bundle = state instanceof android.os.Bundle
                    ? (android.os.Bundle) state : new android.os.Bundle();
            bundle.putString(TABS_KEY, tabsKey());
            return bundle;
        }

        @Override
        public void restoreState(@Nullable final android.os.Parcelable state,
                                 @Nullable final ClassLoader loader) {
            if (state instanceof android.os.Bundle
                    && !tabsKey().equals(((android.os.Bundle) state).getString(TABS_KEY))) {
                final android.os.Bundle bundle = (android.os.Bundle) state;
                bundle.setClassLoader(loader);
                final androidx.fragment.app.FragmentTransaction remove =
                        fragmentManager.beginTransaction();
                for (final String key : bundle.keySet()) {
                    if (key.matches("f\\d+")) {
                        final Fragment old = fragmentManager.getFragment(bundle, key);
                        if (old != null) {
                            remove.remove(old);
                        }
                    }
                }
                remove.commitAllowingStateLoss();
                droppedSavedPages = true;
                return;
            }
            super.restoreState(state, loader);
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
