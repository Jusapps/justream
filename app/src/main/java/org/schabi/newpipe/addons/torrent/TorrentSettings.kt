package org.schabi.newpipe.addons.torrent

import android.content.Context
import android.net.ConnectivityManager
import androidx.preference.PreferenceManager

/** Torrent playback is off until the user turns it on, and then by default only on Wi-Fi. */
object TorrentSettings {
    // the same keys as res/xml/video_audio_settings.xml (strings_addons.xml)
    private const val ENABLED = "addons_torrents_enabled"
    private const val WIFI_ONLY = "addons_torrents_wifi_only"

    private fun prefs(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

    fun isEnabled(context: Context) = prefs(context).getBoolean(ENABLED, false)

    fun isWifiOnly(context: Context) = prefs(context).getBoolean(WIFI_ONLY, true)

    fun isMetered(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    /** Why torrent sources can't play right now, or null when they can. */
    fun blockedReason(context: Context): String? = when {
        !isEnabled(context) -> "Torrent playback is off. Turn it on in Settings → Player."
        isWifiOnly(context) && isMetered(context) -> "Torrent playback is set to Wi-Fi only."
        else -> null
    }
}
