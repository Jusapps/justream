package org.schabi.newpipe.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import org.schabi.newpipe.addons.service.AddonService
import org.schabi.newpipe.addons.service.Links
import org.schabi.newpipe.ui.theme.AppTheme
import org.schabi.newpipe.util.NavigationHelper

/** One of the add-ons service's tabs: Discover, Categories or Settings. */
class AddonPageFragment : Fragment(), AddonNavigator {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val page = requireArguments().getInt(ARG_PAGE)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme(requireContext()) {
                    Surface(color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
                        when (page) {
                            DISCOVER -> DiscoverScreen(this@AddonPageFragment)
                            CATEGORIES -> CategoriesScreen(this@AddonPageFragment)
                            else -> AddonsScreen()
                        }
                    }
                }
            }
        }
    }

    override fun openTitle(m: MetaPreview) {
        if (AddonService.isWatchedDirectly(m.type)) {
            openWatched(Links.watch(m.type, m.id), m.name)
        } else {
            NavigationHelper.openPlaylistFragment(requireActivity().supportFragmentManager,
                AddonService.SERVICE_ID, Links.title(m.type, m.id), m.name)
        }
    }

    override fun openWatched(url: String, title: String) {
        NavigationHelper.openVideoDetail(requireContext(), AddonService.SERVICE_ID, url, title, null, false)
    }

    override fun openCatalog(kioskId: String) {
        runCatching {
            NavigationHelper.openKioskFragment(requireActivity().supportFragmentManager, AddonService.SERVICE_ID, kioskId)
        }
    }

    companion object {
        const val DISCOVER = 0
        const val CATEGORIES = 1
        const val ADDONS = 2
        private const val ARG_PAGE = "page"

        fun newInstance(page: Int) = AddonPageFragment().apply { arguments = Bundle().apply { putInt(ARG_PAGE, page) } }
    }
}
