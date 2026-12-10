package org.schabi.newpipe.info_list.dialog;

import static org.schabi.newpipe.MainActivity.DEBUG;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.App;
import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.helper.PlayerHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Dialog for a {@link StreamInfoItem}.
 * The dialog's content are actions that can be performed on the {@link StreamInfoItem}.
 * This dialog is mostly used for longpress context menus.
 */
public final class InfoItemDialog {
    private static final String TAG = Build.class.getSimpleName();
    /**
     * Ideally, {@link InfoItemDialog} would extend {@link AlertDialog}.
     * However, extending {@link AlertDialog} requires many additional lines
     * and brings more complexity to this class, especially the constructor.
     * To circumvent this, an {@link AlertDialog.Builder} is used in the constructor.
     * Its result is stored in this class variable to allow access via the {@link #show()} method.
     */
    private final android.app.Dialog dialog;

    /** Actions shown as tiles at the top of the sheet, in this order, when available. */
    private static final int[] TILE_ORDER = {
            R.string.start_here_on_background,
            R.string.start_here_on_popup,
            R.string.add_to_playlist,
            R.string.share,
            R.string.download,
    };

    /** Short names for tiles, which have little room. */
    private static String tileLabel(final Context context, final StreamDialogEntry entry) {
        if (entry.resource == R.string.start_here_on_background) {
            return context.getString(R.string.controls_background_title);
        } else if (entry.resource == R.string.start_here_on_popup) {
            return context.getString(R.string.controls_popup_title);
        }
        return entry.getString(context);
    }

    @androidx.annotation.DrawableRes
    private static int iconFor(final int labelRes) {
        if (labelRes == R.string.start_here_on_background) {
            return R.drawable.ic_headset;
        } else if (labelRes == R.string.start_here_on_popup) {
            return R.drawable.ic_picture_in_picture;
        } else if (labelRes == R.string.add_to_playlist) {
            return R.drawable.ic_playlist_add;
        } else if (labelRes == R.string.share) {
            return R.drawable.ic_share;
        } else if (labelRes == R.string.download) {
            return R.drawable.ic_file_download;
        } else if (labelRes == R.string.enqueue_stream) {
            return R.drawable.ic_playlist_play;
        } else if (labelRes == R.string.enqueue_next_stream) {
            return R.drawable.ic_next;
        } else if (labelRes == R.string.open_in_browser) {
            return R.drawable.ic_language;
        } else if (labelRes == R.string.mark_as_watched) {
            return R.drawable.ic_visibility_on;
        } else if (labelRes == R.string.show_channel_details) {
            return R.drawable.ic_person;
        } else if (labelRes == R.string.subscribe_to_channel) {
            return R.drawable.ic_subscriptions;
        } else if (labelRes == R.string.add_to_filter_list) {
            return R.drawable.ic_filter_alt;
        } else if (labelRes == R.string.delete) {
            return R.drawable.ic_delete;
        } else if (labelRes == R.string.set_as_playlist_thumbnail) {
            return R.drawable.ic_crop_portrait;
        } else if (labelRes == R.string.navigate_to) {
            return R.drawable.ic_explore;
        } else if (labelRes == R.string.show_stream_details) {
            return R.drawable.ic_info_outline;
        }
        return R.drawable.ic_more_vert;
    }

    private InfoItemDialog(@NonNull final Activity activity,
                           @NonNull final Fragment fragment,
                           @NonNull final StreamInfoItem info,
                           @NonNull final List<StreamDialogEntry> entries) {

        dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(activity);
        final View sheet = View.inflate(activity, R.layout.item_sheet, null);

        ((TextView) sheet.findViewById(R.id.sheetTitle)).setText(info.getName());
        final TextView subtitle = sheet.findViewById(R.id.sheetSubtitle);
        if (info.getUploaderName() != null && !info.getUploaderName().isEmpty()) {
            subtitle.setText(info.getUploaderName());
        } else {
            subtitle.setVisibility(View.GONE);
        }
        final android.widget.ImageView thumbnail = sheet.findViewById(R.id.sheetThumbnail);
        if (info.getThumbnailUrl() != null && !info.getThumbnailUrl().isEmpty()) {
            org.schabi.newpipe.util.PicassoHelper.loadThumbnail(info.getThumbnailUrl())
                    .into(thumbnail);
        }

        // Run an entry's action, if the screen that opened the menu is still there.
        final java.util.function.Consumer<StreamDialogEntry> run = entry -> {
            dialog.dismiss();
            if (fragment.getView() == null
                    || !fragment.getViewLifecycleOwner().getLifecycle().getCurrentState()
                    .isAtLeast(Lifecycle.State.STARTED)) {
                return;
            }
            entry.action.onClick(fragment, info);
        };

        // The most used actions become big tiles; the rest are rows, in their usual order.
        final List<StreamDialogEntry> tiles = new ArrayList<>();
        for (final int res : TILE_ORDER) {
            for (final StreamDialogEntry e : entries) {
                if (e.resource == res && tiles.size() < 4) {
                    tiles.add(e);
                }
            }
        }
        final android.widget.LinearLayout tileRow = sheet.findViewById(R.id.sheetTiles);
        if (tiles.size() < 2) {
            tiles.clear();
            tileRow.setVisibility(View.GONE);
        }
        for (final StreamDialogEntry entry : tiles) {
            final View tile = android.view.LayoutInflater.from(activity)
                    .inflate(R.layout.item_sheet_tile, tileRow, false);
            ((android.widget.ImageView) tile.findViewById(R.id.tileIcon))
                    .setImageResource(iconFor(entry.resource));
            ((TextView) tile.findViewById(R.id.tileLabel)).setText(tileLabel(activity, entry));
            tile.setContentDescription(entry.getString(activity));
            org.schabi.newpipe.util.Motion.attachPressFeedback(tile);
            tile.setOnClickListener(v -> run.accept(entry));
            tileRow.addView(tile);
        }
        final android.widget.LinearLayout rows = sheet.findViewById(R.id.sheetRows);
        for (final StreamDialogEntry entry : entries) {
            if (tiles.contains(entry)) {
                continue;
            }
            final View row = android.view.LayoutInflater.from(activity)
                    .inflate(R.layout.item_sheet_row, rows, false);
            ((android.widget.ImageView) row.findViewById(R.id.rowIcon))
                    .setImageResource(iconFor(entry.resource));
            ((TextView) row.findViewById(R.id.rowLabel)).setText(entry.getString(activity));
            row.setOnClickListener(v -> run.accept(entry));
            rows.addView(row);
        }

        // the same floating card as every dialog (the sheet's own surface is see-through)
        sheet.setBackground(org.schabi.newpipe.ui.theme.GlassCardDrawable.forView(
                dialog.getContext(), R.dimen.space_m, R.dimen.radius_l, true));
        dialog.setContentView(sheet);
        ((com.google.android.material.bottomsheet.BottomSheetDialog) dialog).getBehavior()
                .setState(com.google.android.material.bottomsheet.BottomSheetBehavior
                        .STATE_EXPANDED);

        final Lifecycle viewLifecycle = fragment.getViewLifecycleOwner().getLifecycle();
        viewLifecycle.addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull final LifecycleOwner owner) {
                dialog.dismiss();
                viewLifecycle.removeObserver(this);
            }
        });

    }

    public void show() {
        dialog.show();
    }

    /**
     * <p>Builder to generate a {@link InfoItemDialog} for a {@link StreamInfoItem}.</p>
     * Use {@link #addEntry(StreamDialogDefaultEntry)}
     * and {@link #addAllEntries(StreamDialogDefaultEntry...)} to add options to the dialog.
     * <br>
     * Custom actions for entries can be set using
     * {@link #setAction(StreamDialogDefaultEntry, StreamDialogEntry.StreamDialogEntryAction)}.
     */
    public static class Builder {
        @NonNull private final Activity activity;
        @NonNull private final Context context;
        @NonNull private final StreamInfoItem infoItem;
        @NonNull private final Fragment fragment;
        @NonNull private final List<StreamDialogEntry> entries = new ArrayList<>();
        private final boolean addDefaultEntriesAutomatically;

        /**
         * <p>Create a {@link Builder builder} instance for a {@link StreamInfoItem}
         * that automatically adds the some default entries
         * at the top and bottom of the dialog.</p>
         * The dialog has the following structure:
         * <pre>
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | ENQUEUE                                    |
         *     | ENQUEUE_NEXT                               |
         *     | START_ON_BACKGROUND                        |
         *     | START_ON_POPUP                             |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | entries added manually with                |
         *     | addEntry() and addAllEntries()             |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | APPEND_PLAYLIST                            |
         *     | SHARE                                      |
         *     | OPEN_IN_BROWSER                            |
         *     | MARK_AS_WATCHED                            |
         *     | SHOW_CHANNEL_DETAILS                       |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         * </pre>
         * Please note that some entries are not added depending on the user's preferences,
         * the item's {@link StreamType} and the current player state.
         *
         * @param activity
         * @param context
         * @param fragment
         * @param infoItem the item for this dialog; all entries and their actions work with
         *                this {@link StreamInfoItem}
         * @throws IllegalArgumentException if <code>activity, context</code>
         *         or resources is <code>null</code>
         */
        public Builder(final Activity activity,
                       final Context context,
                       @NonNull final Fragment fragment,
                       @NonNull final StreamInfoItem infoItem) {
            this(activity, context, fragment, infoItem, true);
        }

        /**
         * <p>Create an instance of this {@link Builder} for a {@link StreamInfoItem}.</p>
         * <p>If {@code addDefaultEntriesAutomatically} is set to {@code true},
         * some default entries are added to the top and bottom of the dialog.</p>
         * The dialog has the following structure:
         * <pre>
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | ENQUEUE                                    |
         *     | ENQUEUE_NEXT                               |
         *     | START_ON_BACKGROUND                        |
         *     | START_ON_POPUP                             |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | entries added manually with                |
         *     | addEntry() and addAllEntries()             |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         *     | APPEND_PLAYLIST                            |
         *     | SHARE                                      |
         *     | OPEN_IN_BROWSER                            |
         *     | MARK_AS_WATCHED                            |
         *     | SHOW_CHANNEL_DETAILS                       |
         *     + - - - - - - - - - - - - - - - - - - - - - -+
         * </pre>
         * Please note that some entries are not added depending on the user's preferences,
         * the item's {@link StreamType} and the current player state.
         *
         * @param activity
         * @param context
         * @param fragment
         * @param infoItem
         * @param addDefaultEntriesAutomatically
         *        whether default entries added with {@link #addDefaultBeginningEntries()}
         *        and {@link #addDefaultEndEntries()} are added automatically when generating
         *        the {@link InfoItemDialog}.
         *        <br/>
         *        Entries added with {@link #addEntry(StreamDialogDefaultEntry)} and
         *        {@link #addAllEntries(StreamDialogDefaultEntry...)} are added in between.
         * @throws IllegalArgumentException if <code>activity, context</code>
         * or resources is <code>null</code>
         */
        public Builder(final Activity activity,
                       final Context context,
                       @NonNull final Fragment fragment,
                       @NonNull final StreamInfoItem infoItem,
                       final boolean addDefaultEntriesAutomatically) {
            if (activity == null || context == null || context.getResources() == null) {
                if (DEBUG) {
                    Log.d(TAG, "activity, context or resources is null: activity = "
                            + activity + ", context = " + context);
                }
                throw new IllegalArgumentException("activity, context or resources is null");
            }
            this.activity = activity;
            this.context = context;
            this.fragment = fragment;
            this.infoItem = infoItem;
            this.addDefaultEntriesAutomatically = addDefaultEntriesAutomatically;
            if (addDefaultEntriesAutomatically) {
                addDefaultBeginningEntries();
            }
        }

        /**
         * Adds a new entry and appends it to the current entry list.
         * @param entry the entry to add
         * @return the current {@link Builder} instance
         */
        public Builder addEntry(@NonNull final StreamDialogDefaultEntry entry) {
            entries.add(entry.toStreamDialogEntry());
            return this;
        }

        /**
         * Adds new entries. These are appended to the current entry list.
         * @param newEntries the entries to add
         * @return the current {@link Builder} instance
         */
        public Builder addAllEntries(@NonNull final StreamDialogDefaultEntry... newEntries) {
            Stream.of(newEntries).forEach(this::addEntry);
            return this;
        }

        /**
         * <p>Change an entries' action that is called when the entry is selected.</p>
         * <p><strong>Warning:</strong> Only use this method when the entry has been already added.
         * Changing the action of an entry which has not been added to the Builder yet
         * does not have an effect.</p>
         * @param entry the entry to change
         * @param action the action to perform when the entry is selected
         * @return the current {@link Builder} instance
         */
        public Builder setAction(@NonNull final StreamDialogDefaultEntry entry,
                              @NonNull final StreamDialogEntry.StreamDialogEntryAction action) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).resource == entry.resource) {
                    entries.set(i, new StreamDialogEntry(entry.resource, action));
                    return this;
                }
            }
            return this;
        }

        /**
         * Adds {@link StreamDialogDefaultEntry#ENQUEUE} if the player is open and
         * {@link StreamDialogDefaultEntry#ENQUEUE_NEXT} if there are multiple streams
         * in the play queue.
         * @return the current {@link Builder} instance
         */
        public Builder addEnqueueEntriesIfNeeded() {
            if (PlayerHolder.getInstance().isPlayQueueReady()) {
                addEntry(StreamDialogDefaultEntry.ENQUEUE);

                if (PlayerHolder.getInstance().getQueueSize() > 1) {
                    addEntry(StreamDialogDefaultEntry.ENQUEUE_NEXT);
                }
            }
            return this;
        }

        /**
         * Adds the {@link StreamDialogDefaultEntry#START_HERE_ON_BACKGROUND}.
         * If the {@link #infoItem} is not a pure audio (live) stream,
         * {@link StreamDialogDefaultEntry#START_HERE_ON_POPUP} is added, too.
         * @return the current {@link Builder} instance
         */
        public Builder addStartHereEntries() {
            addEntry(StreamDialogDefaultEntry.START_HERE_ON_BACKGROUND);
            if (infoItem.getStreamType() != StreamType.AUDIO_STREAM
                    && infoItem.getStreamType() != StreamType.AUDIO_LIVE_STREAM) {
                addEntry(StreamDialogDefaultEntry.START_HERE_ON_POPUP);
            }
            return this;
        }

        /**
         * Adds {@link StreamDialogDefaultEntry#MARK_AS_WATCHED} if the watch history is enabled
         * and the stream is not a livestream.
         * @return the current {@link Builder} instance
         */
        public Builder addMarkAsWatchedEntryIfNeeded() {
            final boolean isWatchHistoryEnabled = PreferenceManager
                    .getDefaultSharedPreferences(context)
                    .getBoolean(context.getString(R.string.enable_watch_history_key), true);
            if (isWatchHistoryEnabled
                    && infoItem.getStreamType() != StreamType.LIVE_STREAM
                    && infoItem.getStreamType() != StreamType.AUDIO_LIVE_STREAM) {
                addEntry(StreamDialogDefaultEntry.MARK_AS_WATCHED);
            }
            return this;
        }

        /**
         * Add the entries which are usually at the top of the action list.
         * <br/>
         * This method adds the "enqueue" (see {@link #addEnqueueEntriesIfNeeded()})
         * and "start here" (see {@link #addStartHereEntries()} entries.
         * @return the current {@link Builder} instance
         */
        public Builder addDefaultBeginningEntries() {
            addEnqueueEntriesIfNeeded();
            addStartHereEntries();
            return this;
        }

        /**
         * Add the entries which are usually at the bottom of the action list.
         * @return the current {@link Builder} instance
         */
        public Builder addDefaultEndEntries() {
            addAllEntries(
                    StreamDialogDefaultEntry.DOWNLOAD,
                    StreamDialogDefaultEntry.APPEND_PLAYLIST,
                    StreamDialogDefaultEntry.SHARE,
                    StreamDialogDefaultEntry.OPEN_IN_BROWSER
            );
            addMarkAsWatchedEntryIfNeeded();
            addEntry(StreamDialogDefaultEntry.SHOW_CHANNEL_DETAILS);
            addEntry(StreamDialogDefaultEntry.ADD_TO_FILTER_LIST);
            addEntry(StreamDialogDefaultEntry.SUBSCRIBE_TO_CHANNEL);
            return this;
        }

        /**
         * Creates the {@link InfoItemDialog}.
         * @return a new instance of {@link InfoItemDialog}
         */
        public InfoItemDialog create() {
            if (addDefaultEntriesAutomatically) {
                addDefaultEndEntries();
            }
            return new InfoItemDialog(this.activity, this.fragment, this.infoItem, this.entries);
        }

        public static void reportErrorDuringInitialization(final Throwable throwable,
                                                           final InfoItem item) {
            ErrorUtil.showSnackbar(App.getApp().getBaseContext(), new ErrorInfo(
                    throwable,
                    UserAction.OPEN_INFO_ITEM_DIALOG,
                    "none",
                    item.getServiceId()));
        }
    }
}
