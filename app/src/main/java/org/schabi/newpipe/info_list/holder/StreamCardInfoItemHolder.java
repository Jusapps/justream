package org.schabi.newpipe.info_list.holder;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.PicassoHelper;
import org.schabi.newpipe.util.RoundedCorners;

/**
 * Big feed layout for a stream: full-width thumbnail, then the channel picture beside the title
 * and a "channel • views • date" line.
 */
public class StreamCardInfoItemHolder extends StreamInfoItemHolder {
    private static final float THUMBNAIL_RADIUS_DP = 14f;
    private final ImageView avatarView;
    private final View metaDot;

    public StreamCardInfoItemHolder(final InfoItemBuilder infoItemBuilder, final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_stream_card_item, parent);
        avatarView = itemView.findViewById(R.id.itemUploaderAvatarView);
        metaDot = itemView.findViewById(R.id.itemMetaDot);
        RoundedCorners.apply(itemThumbnailView, THUMBNAIL_RADIUS_DP);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);
        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;

        // the dot only separates two non-empty parts
        final CharSequence details = itemAdditionalDetails.getText();
        final boolean hasUploader = item.getUploaderName() != null
                && !item.getUploaderName().isEmpty();
        metaDot.setVisibility(hasUploader && details != null && details.length() > 0
                ? View.VISIBLE : View.GONE);

        final String avatarUrl = item.getUploaderAvatarUrl();
        if (avatarUrl == null || avatarUrl.isEmpty()) {
            avatarView.setVisibility(View.GONE);
        } else {
            avatarView.setVisibility(View.VISIBLE);
            avatarView.setImageDrawable(null);
            PicassoHelper.loadAvatar(avatarUrl).into(avatarView);
        }
    }
}
