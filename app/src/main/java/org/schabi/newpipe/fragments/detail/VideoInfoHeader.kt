package org.schabi.newpipe.fragments.detail

import android.content.Context
import android.graphics.Bitmap
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentVideoDetailBinding
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.ui.theme.PlaYtTheme
import org.schabi.newpipe.ui.theme.SkeletonBox
import org.schabi.newpipe.ui.theme.SmoothCornerShape
import org.schabi.newpipe.ui.theme.StaggeredEntrance
import org.schabi.newpipe.ui.theme.rememberMorphShape
import org.schabi.newpipe.ui.theme.polishedClickable
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.PicassoHelper

/** Everything the video page header shows. */
data class VideoInfoUi(
    val title: String = "",
    val loaded: Boolean = false,
    val meta: String = "",
    val channelName: String = "",
    val channelDetail: String = "",
    val avatarUrl: String? = null,
    val likes: String? = null,
    val dislikes: String? = null,
    val actions: List<HeaderAction> = emptyList()
)

enum class HeaderAction(val icon: ImageVector, val labelRes: Int) {
    BACKGROUND(Icons.Rounded.Headphones, R.string.controls_background_title),
    POPUP(Icons.Rounded.PictureInPictureAlt, R.string.controls_popup_title),
    ADD_TO_PLAYLIST(Icons.Rounded.PlaylistAdd, R.string.a11y_add_to_playlist),
    DOWNLOAD(Icons.Rounded.Download, R.string.download),
    SHARE(Icons.Rounded.Share, R.string.share),
    BROWSER(Icons.Rounded.OpenInBrowser, R.string.open_in_browser),
    SLEEP_TIMER(Icons.Rounded.Bedtime, R.string.sleep_timer_length_title),
    CAST(Icons.Rounded.Cast, R.string.cast_to_pipepipe)
}

/**
 * Drives the Compose header of the video page. The old title, channel and button views stay in
 * the layout (hidden) and keep all their behaviour: the header only forwards taps to them, so
 * every action works exactly as before.
 */
class VideoInfoHeaderController(
    private val composeView: ComposeView,
    private val binding: FragmentVideoDetailBinding
) {
    private var state by mutableStateOf(VideoInfoUi())

    init {
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
        )
        composeView.setContent {
            PlaYtTheme(composeView.context) {
                VideoInfoHeader(state, ::onAction, ::onLongAction, ::onChannel, ::onChannelLong, ::onTitleLong)
            }
        }
        // The title can change after loading (e.g. DeArrow's honest titles), so follow the view.
        binding.detailVideoTitleView.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                state = state.copy(title = s?.toString().orEmpty())
            }
        })
    }

    fun showLoading() {
        state = VideoInfoUi(title = binding.detailVideoTitleView.text?.toString().orEmpty())
    }

    fun bind(info: StreamInfo) {
        val context = composeView.context
        state = VideoInfoUi(
            title = binding.detailVideoTitleView.text?.toString().orEmpty(),
            loaded = true,
            meta = metaLine(context, info),
            channelName = info.subChannelName.takeUnless { it.isNullOrEmpty() }
                ?: info.uploaderName.orEmpty(),
            channelDetail = channelDetail(context, info),
            avatarUrl = info.subChannelAvatarUrl.takeUnless { it.isNullOrEmpty() }
                ?: info.uploaderAvatarUrl,
            likes = info.likeCount.takeIf { it >= 0 }?.let { Localization.shortCount(context, it) },
            dislikes = info.dislikeCount.takeIf {
                it >= 0 && androidx.preference.PreferenceManager
                    .getDefaultSharedPreferences(context)
                    .getBoolean(context.getString(R.string.show_dislike_key), false)
            }?.let { Localization.shortCount(context, it) },
            actions = HeaderAction.entries.filter { legacyView(it).visibility == View.VISIBLE }
        )
    }

    private fun legacyView(action: HeaderAction): View = when (action) {
        HeaderAction.BACKGROUND -> binding.detailControlsBackground
        HeaderAction.POPUP -> binding.detailControlsPopup
        HeaderAction.ADD_TO_PLAYLIST -> binding.detailControlsPlaylistAppend
        HeaderAction.DOWNLOAD -> binding.detailControlsDownload
        HeaderAction.SHARE -> binding.detailControlsShare
        HeaderAction.BROWSER -> binding.detailControlsOpenInBrowser
        HeaderAction.SLEEP_TIMER -> binding.detailControlsStartSleepTimer
        HeaderAction.CAST -> binding.detailControlsCastPipepipe
    }

    private fun onAction(action: HeaderAction) {
        legacyView(action).performClick()
    }

    private fun onLongAction(action: HeaderAction) {
        legacyView(action).performLongClick()
    }

    private fun onChannel() {
        binding.detailUploaderRootLayout.performClick()
    }

    private fun onChannelLong() {
        binding.detailUploaderRootLayout.performLongClick()
    }

    private fun onTitleLong() {
        binding.detailTitleRootLayout.performLongClick()
    }

    private fun metaLine(context: Context, info: StreamInfo): String {
        val parts = mutableListOf<String>()
        if (info.viewCount >= 0) {
            parts += when (info.streamType) {
                StreamType.AUDIO_LIVE_STREAM -> Localization.listeningCount(context, info.viewCount)
                StreamType.LIVE_STREAM -> Localization.localizeWatchingCount(context, info.viewCount)
                else -> Localization.localizeViewCount(context, info.viewCount)
            }
        }
        val date = info.uploadDate?.let { Localization.relativeTime(it.offsetDateTime()) }
            ?: info.textualUploadDate
        if (!date.isNullOrEmpty() && info.streamType != StreamType.LIVE_STREAM) {
            parts += date
        }
        return parts.joinToString(Localization.DOT_SEPARATOR)
    }

    private fun channelDetail(context: Context, info: StreamInfo): String {
        val parts = mutableListOf<String>()
        if (!info.subChannelName.isNullOrEmpty() && !info.uploaderName.isNullOrEmpty()) {
            parts += context.getString(R.string.video_detail_by, info.uploaderName)
        }
        if (info.uploaderSubscriberCount > -1) {
            parts += Localization.shortSubscriberCount(context, info.uploaderSubscriberCount)
        }
        return parts.joinToString(Localization.DOT_SEPARATOR)
    }
}

private val CardShape = SmoothCornerShape(14.dp)
private val ChipShape = SmoothCornerShape(14.dp)
private val BadgeShape = SmoothCornerShape(12.dp)
private val AvatarShape = SmoothCornerShape(14.dp)

@Composable
fun VideoInfoHeader(
    ui: VideoInfoUi,
    onAction: (HeaderAction) -> Unit,
    onLongAction: (HeaderAction) -> Unit,
    onChannel: () -> Unit,
    onChannelLong: () -> Unit,
    onTitleLong: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 10.dp)
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
    ) {
        TitleBlock(ui, onTitleLong)

        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = ui.loaded,
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 40)) +
                    slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) { it / 10 })
                    .togetherWith(fadeOut(tween(120)))
            },
            label = "headerContent"
        ) { loaded ->
            if (loaded) {
                Column {
                    StaggeredEntrance(index = 0) { ChannelCard(ui, onChannel, onChannelLong) }
                    Spacer(Modifier.height(12.dp))
                    ActionRow(ui.actions, onAction, onLongAction)
                }
            } else {
                HeaderSkeleton()
            }
        }
    }
}

@Composable
private fun TitleBlock(ui: VideoInfoUi, onTitleLong: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "chevron"
    )
    val expandLabel = stringResource(R.string.a11y_more_details)
    val stateLabel = stringResource(if (expanded) R.string.a11y_expanded else R.string.a11y_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(SmoothCornerShape(16.dp))
            .polishedClickable(label = expandLabel, pressedScale = 0.985f, onLongClick = onTitleLong) {
                expanded = !expanded
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics { stateDescription = stateLabel },
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = ui.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) 10 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(4.dp))
            AnimatedContent(
                targetState = ui.meta,
                transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(90))) },
                label = "meta"
            ) { meta ->
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    SkeletonBox(
                        Modifier.padding(top = 4.dp).width(150.dp).height(12.dp),
                        RoundedCornerShape(6.dp)
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 8.dp, top = 2.dp)
                .size(24.dp)
                .rotate(rotation)
        )
    }
}

@Composable
private fun ChannelCard(ui: VideoInfoUi, onChannel: () -> Unit, onChannelLong: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.5f), CardShape)
    ) {
        Row(
            Modifier
                .clip(CardShape)
                .polishedClickable(pressedScale = 0.98f, onLongClick = onChannelLong, onClick = onChannel)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(ui.avatarUrl, ui.channelName)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ui.channelName,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (ui.channelDetail.isNotEmpty()) {
                    Text(
                        text = ui.channelDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (ui.likes != null || ui.dislikes != null) {
                Spacer(Modifier.width(8.dp))
                RatingCapsule(ui.likes, ui.dislikes)
            }
        }
    }
}

@Composable
private fun RatingCapsule(likes: String?, dislikes: String?) {
    val scheme = MaterialTheme.colorScheme
    val likesLabel = stringResource(R.string.a11y_likes_count, likes ?: "")
    Row(
        Modifier
            .clip(BadgeShape)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = likesLabel },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (likes != null) {
            Icon(Icons.Rounded.ThumbUp, null, Modifier.size(16.dp), tint = scheme.onSurface)
            Text(likes, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        }
        if (dislikes != null) {
            Box(Modifier.width(1.dp).height(14.dp).background(scheme.outlineVariant))
            Icon(Icons.Rounded.ThumbDown, null, Modifier.size(16.dp), tint = scheme.onSurface)
            Text(dislikes, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        }
    }
}

@Composable
private fun Avatar(url: String?, name: String) {
    val scheme = MaterialTheme.colorScheme
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = if (url.isNullOrEmpty() || !PicassoHelper.getShouldLoadImages()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { PicassoHelper.loadAvatar(url).get() }.getOrNull()
            }
        }
    }
    Box(
        Modifier
            .size(44.dp)
            .clip(AvatarShape)
            .background(scheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().take(1).uppercase(),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurfaceVariant
        )
        AnimatedVisibility(
            visible = bitmap != null,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.92f)
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(AvatarShape)
                )
            }
        }
    }
}

@Composable
private fun ActionRow(
    actions: List<HeaderAction>,
    onAction: (HeaderAction) -> Unit,
    onLongAction: (HeaderAction) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(actions, key = { _, it -> it.name }) { index, action ->
            StaggeredEntrance(index = index + 2, fromX = 0.35f, fromY = 0f) {
            ActionChip(
                action = action,
                accent = action == HeaderAction.BACKGROUND,
                onClick = { onAction(action) },
                onLongClick = if (action == HeaderAction.ADD_TO_PLAYLIST ||
                    action == HeaderAction.DOWNLOAD) {
                    { onLongAction(action) }
                } else {
                    null
                }
            )
            }
        }
    }
}

@Composable
private fun ActionChip(
    action: HeaderAction,
    accent: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (accent) scheme.primaryContainer else scheme.surfaceContainerHigh
    val content = if (accent) scheme.onPrimaryContainer else scheme.onSurface
    val label = stringResource(action.labelRes)
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberMorphShape(interaction, rest = 14.dp, pressed = 24.dp)
    Row(
        Modifier
            .height(48.dp)
            .clip(shape)
            .background(container)
            .polishedClickable(
                interactionSource = interaction,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(action.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

@Composable
private fun HeaderSkeleton() {
    Column {
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(CardShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBox(Modifier.size(44.dp), AvatarShape)
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(Modifier.width(140.dp).height(13.dp), RoundedCornerShape(6.dp))
                SkeletonBox(Modifier.width(90.dp).height(11.dp), RoundedCornerShape(6.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(3) {
                SkeletonBox(Modifier.width(118.dp).height(48.dp), ChipShape)
            }
        }
    }
}
