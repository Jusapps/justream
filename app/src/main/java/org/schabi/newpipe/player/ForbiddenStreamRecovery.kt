package org.schabi.newpipe.player

import android.util.Log
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.upstream.HttpDataSource.InvalidResponseCodeException
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubePlayerClientFallback
import org.schabi.newpipe.util.InfoCache

/**
 * YouTube sometimes refuses (HTTP 403) the stream links one player client was given, while
 * another client's links play. Retrying the same links fails again, so the cached stream info is
 * dropped and the video is extracted anew with that client skipped.
 */
internal object ForbiddenStreamRecovery {
    private const val TAG = "ForbiddenStream"
    private const val MAX_RETRIES = 3
    private const val WINDOW_MS = 10 * 60 * 1000L

    private var lastUrl: String? = null
    private var retries = 0
    private var firstRetryMs = 0L

    /** @return whether playback is being retried with another client */
    fun tryRecover(player: Player, error: PlaybackException): Boolean {
        if (!isForbidden(error)) return false
        val item = player.currentItem ?: return false
        val youtube = ServiceList.YouTube
        if (item.serviceId != youtube.serviceId) return false
        val videoId = runCatching { youtube.streamLHFactory.getId(item.url) }.getOrNull()
            ?: return false

        val now = System.currentTimeMillis()
        if (item.url != lastUrl || now - firstRetryMs > WINDOW_MS) {
            lastUrl = item.url
            retries = 0
            firstRetryMs = now
        }
        if (retries >= MAX_RETRIES || !YoutubePlayerClientFallback.avoidServedClient(videoId)) {
            return false
        }
        retries++
        Log.w(TAG, "Stream links refused (403), extracting $videoId again with another client")
        InfoCache.getInstance().removeInfo(item.serviceId, item.url, InfoItem.InfoType.STREAM)
        player.setRecovery()
        player.reloadPlayQueueManager()
        return true
    }

    private fun isForbidden(error: PlaybackException): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is InvalidResponseCodeException && cause.responseCode == 403) return true
            if (cause.message?.contains("Response code: 403") == true) return true
            cause = cause.cause
        }
        return false
    }
}
