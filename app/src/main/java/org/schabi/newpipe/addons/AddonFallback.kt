package org.schabi.newpipe.addons

import android.widget.Toast
import com.google.android.exoplayer2.PlaybackException
import org.schabi.newpipe.addons.service.AddonService
import org.schabi.newpipe.addons.service.SourceLists
import org.schabi.newpipe.player.Player

/**
 * When an add-on source fails to play (dead torrent, broken link, a format the phone can't
 * decode), the player moves on to the next source in the recommended order by itself, instead
 * of stopping with an error. Other services are left to the player's usual error handling.
 */
object AddonFallback {
    private val tried = object : LinkedHashMap<String, MutableSet<String>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableSet<String>>) = size > 8
    }

    /** True when it switched to another source (the error is then handled). */
    @JvmStatic
    fun onError(player: Player, error: PlaybackException): Boolean {
        val info = player.currentStreamInfo.orElse(null) ?: return false
        if (!AddonService.isAddonService(info.serviceId)) return false
        val menu = player.menuController
        val current = menu.selectedVideoStream?.resolution ?: return false
        val next = synchronized(tried) {
            val done = tried.getOrPut(info.url) { mutableSetOf() }
            done += current
            SourceLists.get(info.url)?.firstOrNull { it.label != null && it.label !in done }
        } ?: return false
        if (!menu.selectVideoStream(next.label!!)) return false
        Toast.makeText(player.context, "That source didn't play: trying the next one", Toast.LENGTH_SHORT).show()
        return true
    }
}
