package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;

/**
 * The app's top bar. While it is shown as a search field, its text is the search placeholder,
 * so page titles set by the pages underneath are ignored until it becomes a title bar again.
 */
public class PlaytToolbar extends Toolbar {
    @Nullable
    private CharSequence lockedTitle;
    /** The title pages asked for most recently, shown again once the lock is released. */
    @Nullable
    private CharSequence requestedTitle;

    public PlaytToolbar(@NonNull final Context context) {
        super(context);
    }

    public PlaytToolbar(@NonNull final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    public PlaytToolbar(@NonNull final Context context, @Nullable final AttributeSet attrs,
                        final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Show this text and ignore other titles; null releases the lock. */
    public void lockTitle(@Nullable final CharSequence title) {
        lockedTitle = title;
        super.setTitle(title != null ? title : requestedTitle);
    }

    @Override
    public void setTitle(final CharSequence title) {
        requestedTitle = title;
        super.setTitle(lockedTitle != null ? lockedTitle : title);
    }
}
