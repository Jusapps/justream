package org.schabi.newpipe.player

import android.view.View
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.Tracks
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.trackselection.TrackSelectionOverride
import com.google.android.exoplayer2.ui.CaptionStyleCompat
import com.google.android.exoplayer2.ui.SubtitleView
import org.schabi.newpipe.R
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.util.AudioStreamSelector
import java.util.stream.Collectors

/**
 * Owns the caption and audio track selection of a [Player].
 *
 * The subtitle view styling, the translation of ExoPlayer's [Tracks] into the available caption
 * languages and audio tracks, and the audio track selection (preferred languages for SABR
 * sources, a play queue manager reload otherwise) all live here. [Player] only keeps delegate
 * methods with the same names, so [PlayerMenuController] and the ExoPlayer listener callbacks are
 * unaffected.
 */
class PlayerTracksController(private val player: Player) {

    /**
     * Builds the subtitle view from the user's caption style and scale preferences.
     */
    fun setupSubtitleView() {
        val context = player.getContext()
        val binding = player.binding
        val captionScale = PlayerHelper.getCaptionScale(context)
        val captionStyle = PlayerHelper.getCaptionStyle(context)
        if (player.popupPlayerSelected()) {
            val captionRatio = (captionScale - 1.0f) / 5.0f + 1.0f
            binding.subtitleView.setFractionalTextSize(
                SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionRatio
            )
        } else {
            binding.subtitleView.setFractionalTextSize(
                SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionScale
            )
        }
        binding.subtitleView.setApplyEmbeddedStyles(captionStyle === CaptionStyleCompat.DEFAULT)
        binding.subtitleView.setStyle(captionStyle)
    }

    fun onTextTracksChanged(currentTrack: Tracks) {
        val binding = player.binding ?: return
        val trackSelector = player.trackSelector

        val trackTypeTextSupported = !currentTrack.containsType(C.TRACK_TYPE_TEXT)
            || currentTrack.isTypeSupported(C.TRACK_TYPE_TEXT, false)
        if (trackSelector.currentMappedTrackInfo == null || !trackTypeTextSupported) {
            binding.captionTextView.visibility = View.GONE
            return
        }

        // Extract all loaded languages
        val textTracks = currentTrack.groups.stream()
            .filter { trackGroupInfo -> C.TRACK_TYPE_TEXT == trackGroupInfo.type }
            .collect(Collectors.toList())
        val availableLanguages = textTracks.stream()
            .map { it.mediaTrackGroup }
            .filter { textTrack -> textTrack.length > 0 }
            .map { textTrack -> textTrack.getFormat(0).language }
            .collect(Collectors.toList())
            .filterNotNull()

        // Find selected text track
        val selectedTracks = textTracks.stream()
            .filter { it.isSelected }
            .filter { info -> info.mediaTrackGroup.length >= 1 }
            .map { info -> info.mediaTrackGroup.getFormat(0) }
            .findFirst()

        // Build UI
        player.getMenuController().buildCaptionMenu(availableLanguages)
        if (trackSelector.parameters.getRendererDisabled(captionRendererIndex)
            || !selectedTracks.isPresent
        ) {
            // a compact chip: dimmed "CC" when off, the language code when on
            binding.captionTextView.text = "CC"
            binding.captionTextView.alpha = 0.6f
            binding.captionTextView.contentDescription = player.context.getString(R.string.caption_none)
        } else {
            val language = selectedTracks.get().language
            binding.captionTextView.text = language?.substringBefore('-')?.uppercase() ?: "CC"
            binding.captionTextView.alpha = 1f
            binding.captionTextView.contentDescription = language
        }
        binding.captionTextView.visibility =
            if (availableLanguages.isEmpty()) View.GONE else View.VISIBLE
    }

    fun onAudioTracksChanged() {
        val binding = player.binding ?: return

        val optStreamInfo = player.getCurrentStreamInfo()
        if (!optStreamInfo.isPresent) {
            binding.audioTrackTextView.visibility = View.GONE
            return
        }

        val streamInfo = optStreamInfo.get()
        val audioStreams = AudioStreamSelector.getFilteredAudioStreams(
            player.getContext(), streamInfo.audioStreams
        )

        if (audioStreams.size <= 1) {
            // fork: one file with several audio tracks inside (an MKV with two languages)
            // (only for add-on titles, so other services stay as they were)
            val addonTitle = org.schabi.newpipe.addons.service.AddonService.isAddonService(streamInfo.serviceId)
            if (!addonTitle || !showEmbeddedAudioTracks()) binding.audioTrackTextView.visibility = View.GONE
            return
        }

        player.getMenuController().buildAudioTrackMenu(audioStreams)

        val currentAudioTrack = player.getSourceResolver().getAudioTrack()
        val selectedIndex = if (currentAudioTrack != null) {
            var idx = -1
            for (i in audioStreams.indices) {
                if (currentAudioTrack == audioStreams[i].audioTrackId) {
                    idx = i
                    break
                }
            }
            if (idx >= 0) idx else 0
        } else {
            AudioStreamSelector.getDefaultAudioFormat(player.getContext(), audioStreams)
        }

        if (selectedIndex >= 0 && selectedIndex < audioStreams.size) {
            val selected = audioStreams[selectedIndex]
            binding.audioTrackTextView.text = selected.audioTrackName
                ?: (selected.audioLocale ?: "Unknown")
        }

        binding.audioTrackTextView.visibility = View.VISIBLE
    }

    /** fork: the audio tracks inside the playing file, when there are several. */
    private fun showEmbeddedAudioTracks(): Boolean {
        val binding = player.binding ?: return false
        if (player.exoPlayerIsNull()) return false
        val groups = player.simpleExoPlayer.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        if (groups.size <= 1) return false
        player.getMenuController().buildEmbeddedAudioMenu(groups)
        val selected = groups.firstOrNull { it.isSelected } ?: groups.first()
        binding.audioTrackTextView.text = embeddedTrackName(selected, groups.indexOf(selected), short = true)
        binding.audioTrackTextView.visibility = View.VISIBLE
        return true
    }

    /** fork: plays this audio track of the file, without reloading it. */
    fun selectEmbeddedAudioTrack(group: Tracks.Group) {
        if (player.exoPlayerIsNull()) return
        player.trackSelector.setParameters(
            player.trackSelector.buildUponParameters()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        )
    }

    fun setAudioTrack(audioTrackId: String?) {
        player.saveStreamProgressState()
        player.setRecovery()
        player.getSourceResolver().setAudioTrack(audioTrackId)
        if (player.isCurrentStreamSabr() && !player.exoPlayerIsNull()) {
            val parameters: DefaultTrackSelector.Parameters.Builder =
                player.trackSelector.buildUponParameters()
            if (audioTrackId.isNullOrEmpty()) {
                parameters.setPreferredAudioLanguages()
            } else {
                parameters.setPreferredAudioLanguages(
                    audioTrackId.split(Regex("[._-]"), 2)[0]
                )
            }
            player.trackSelector.setParameters(parameters)
            return
        }
        player.reloadPlayQueueManager()
    }

    val captionRendererIndex: Int
        get() {
            if (player.exoPlayerIsNull()) {
                return Player.RENDERER_UNAVAILABLE
            }

            val exoPlayer = player.simpleExoPlayer
            for (t in 0 until exoPlayer.rendererCount) {
                if (exoPlayer.getRendererType(t) == C.TRACK_TYPE_TEXT) {
                    return t
                }
            }

            return Player.RENDERER_UNAVAILABLE
        }
}

/** fork: "English · 5.1 · E-AC3", from what the file says about the track. */
internal fun embeddedTrackName(group: Tracks.Group, index: Int, short: Boolean = false): String {
    val f = group.getTrackFormat(0)
    val language = f.language?.takeIf { it != "und" }?.let {
        java.util.Locale.forLanguageTag(it).getDisplayLanguage().ifEmpty { it }
    }
    val name = f.label ?: language ?: "Track ${index + 1}"
    if (short) return name
    val channels = when (f.channelCount) {
        1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"
        else -> if (f.channelCount > 0) "${f.channelCount} ch" else null
    }
    val codec = f.sampleMimeType?.substringAfter('/')?.removePrefix("x-")?.uppercase()
        ?.replace("VND.DTS", "DTS")?.replace("EAC3", "E-AC3")?.replace("TRUE-HD", "TrueHD")
    return listOfNotNull(name, language?.takeIf { it != name }, channels, codec).joinToString(" · ")
}
