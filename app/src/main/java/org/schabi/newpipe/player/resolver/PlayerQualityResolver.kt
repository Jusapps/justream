package org.schabi.newpipe.player.resolver

import android.content.Context
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.util.AudioStreamSelector
import org.schabi.newpipe.util.VideoStreamSelector
import java.util.function.BooleanSupplier

/**
 * Quality selection policy for the video player.
 *
 * The default resolution comes from a different preference depending on the current player type:
 * the main/video player uses the normal default resolution, while the popup player uses the popup
 * default resolution. Instead of capturing the whole [org.schabi.newpipe.player.Player], the
 * current player type is queried through [isVideoPlayer] only when a resolution is needed.
 */
class PlayerQualityResolver(
    private val context: Context,
    private val isVideoPlayer: BooleanSupplier,
) : QualityResolver {

    override fun getDefaultResolutionIndex(sortedVideos: List<VideoStream>): Int {
        // fork: an add-on title starts with the source its ranking recommends (health, quality
        // setting, size); other services never mark one
        val recommended = sortedVideos.indexOfFirst {
            it.id == org.schabi.newpipe.addons.service.AddonService.RECOMMENDED_STREAM_ID
        }
        if (recommended >= 0) return recommended
        return if (isVideoPlayer.asBoolean) {
            VideoStreamSelector.getDefaultResolutionIndex(context, sortedVideos)
        } else {
            VideoStreamSelector.getPopupDefaultResolutionIndex(context, sortedVideos)
        }
    }

    override fun getOverrideResolutionIndex(
        sortedVideos: List<VideoStream>,
        selectedResolution: String,
        selectedCodec: String?,
    ): Int {
        // fork: add-on sources are told apart by their whole label ("1080p · Add-on · 1.5 GB #2"),
        // not by resolution; on another title the pick doesn't apply: it starts with its own best
        if (sortedVideos.any { it.id == org.schabi.newpipe.addons.service.AddonService.RECOMMENDED_STREAM_ID }) {
            val exact = sortedVideos.indexOfFirst { it.resolution == selectedResolution }
            return if (exact >= 0) exact else getDefaultResolutionIndex(sortedVideos)
        }
        return VideoStreamSelector.getResolutionAndCodecIndex(selectedResolution, selectedCodec, sortedVideos)
    }

    override fun getCurrentAudioQualityIndex(audioStreams: List<AudioStream>): Int =
        AudioStreamSelector.getDefaultAudioFormat(context, audioStreams)
}
