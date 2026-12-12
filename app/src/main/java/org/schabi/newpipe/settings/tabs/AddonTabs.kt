package org.schabi.newpipe.settings.tabs

import android.content.Context
import androidx.fragment.app.Fragment
import org.schabi.newpipe.R
import org.schabi.newpipe.addons.AddonPageFragment

/**
 * The add-ons service's own tabs, shown instead of the saved tabs while it is the selected
 * service. They are never saved, so their ids only need to differ from the saved tab types.
 */
object AddonTabs {
    @JvmStatic
    fun all(): List<Tab> = listOf(Page(AddonPageFragment.DISCOVER), Page(AddonPageFragment.CATEGORIES),
        Page(AddonPageFragment.ADDONS))

    class Page(private val page: Int) : Tab() {
        override fun getTabId(): Int = 900 + page

        override fun getTabName(context: Context): String = context.getString(when (page) {
            AddonPageFragment.DISCOVER -> R.string.addons_discover
            AddonPageFragment.CATEGORIES -> R.string.addons_categories
            else -> R.string.addons_title
        })

        override fun getTabIconRes(context: Context): Int = when (page) {
            AddonPageFragment.DISCOVER -> R.drawable.ic_explore
            AddonPageFragment.CATEGORIES -> R.drawable.ic_apps
            else -> R.drawable.ic_extension
        }

        override fun getFragment(context: Context): Fragment = AddonPageFragment.newInstance(page)
    }
}
