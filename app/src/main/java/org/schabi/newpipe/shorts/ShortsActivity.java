package org.schabi.newpipe.shorts;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.preference.PreferenceManager;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;
import com.google.android.exoplayer2.video.VideoSize;

import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.search.filter.FilterItem;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.dialog.PlaylistDialog;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.helper.PlayerDataSource;
import org.schabi.newpipe.player.helper.PlayerHolder;
import org.schabi.newpipe.player.resolver.PlayerQualityResolver;
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.PicassoHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.external_communication.ShareUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Full-screen vertical player for YouTube Shorts. One Short fills the screen; swiping up moves
 * to the next one, and more Shorts are fetched from a search as the end comes near, so the
 * feed does not run out. A single player is moved from page to page; each Short loops until
 * the user moves on.
 */
public final class ShortsActivity extends AppCompatActivity {

    /** The search that keeps the feed going when the opening list runs out. */
    private static final String DEFAULT_QUERY = "#shorts";
    /** Fetch more Shorts when this few are left. */
    private static final int LOAD_AHEAD = 4;
    /** Search pages to try in a row when a page holds no new Shorts. */
    private static final int MAX_EMPTY_PAGES = 3;

    private static List<StreamInfoItem> pendingItems;
    private static String pendingQuery;

    private final List<StreamInfoItem> items = new ArrayList<>();
    private final Set<String> seenUrls = new HashSet<>();
    private final CompositeDisposable disposables = new CompositeDisposable();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int serviceId = ServiceList.YouTube.getServiceId();

    private ViewPager2 pager;
    private ShortsAdapter adapter;
    private ProgressBar firstLoad;
    private TextView emptyText;
    private ExoPlayer player;
    private VideoPlaybackResolver resolver;

    private String query;
    @Nullable
    private Page nextPage;
    private boolean searchStarted;
    private boolean loadingMore;
    private int emptyPagesInRow;

    private int currentPosition = RecyclerView.NO_POSITION;
    @Nullable
    private ShortHolder currentHolder;
    @Nullable
    private StreamInfo currentInfo;
    @Nullable
    private Disposable currentLoad;
    private boolean userPaused;
    private int recordedPosition = RecyclerView.NO_POSITION;
    private HistoryRecordManager historyManager;
    private int bottomInset;
    private int gestureInset;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (player != null && currentHolder != null && !currentHolder.seeking) {
                final long duration = player.getDuration();
                if (duration > 0) {
                    currentHolder.progress.setProgress(
                            (int) (1000 * player.getCurrentPosition() / duration));
                }
            }
            handler.postDelayed(this, 100);
        }
    };

    /**
     * Open the Shorts player at {@code start}, followed by the other Shorts in {@code list}.
     *
     * @param query search used to keep the feed going; null means trending Shorts
     */
    public static void open(@NonNull final Context context, @NonNull final List<?> list,
                            @NonNull final StreamInfoItem start, @Nullable final String query) {
        final List<StreamInfoItem> shorts = new ArrayList<>();
        shorts.add(start);
        boolean afterStart = false;
        for (final Object o : list) {
            if (o == start) {
                afterStart = true;
            } else if (afterStart && o instanceof StreamInfoItem
                    && ((StreamInfoItem) o).isShortFormContent()) {
                shorts.add((StreamInfoItem) o);
            }
        }
        pendingItems = shorts;
        pendingQuery = query;
        context.startActivity(new Intent(context, ShortsActivity.class));
    }

    /** Open the endless Shorts feed with no particular Short first. */
    public static void openFeed(@NonNull final Context context) {
        pendingItems = Collections.emptyList();
        pendingQuery = null;
        context.startActivity(new Intent(context, ShortsActivity.class));
    }

    /** Whether a tap on this item should open the Shorts player. */
    public static boolean handles(@NonNull final Context context, @NonNull final InfoItem item) {
        return item instanceof StreamInfoItem
                && ((StreamInfoItem) item).isShortFormContent()
                && item.getServiceId() == ServiceList.YouTube.getServiceId()
                && PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.playt_shorts_player_key), true);
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_shorts);

        pager = findViewById(R.id.shortsPager);
        firstLoad = findViewById(R.id.shortsFirstLoad);
        emptyText = findViewById(R.id.shortsEmpty);
        findViewById(R.id.shortsBack).setOnClickListener(v -> finish());

        final View topBar = findViewById(R.id.shortsTopBar);
        ViewCompat.setOnApplyWindowInsetsListener(topBar, (v, insets) -> {
            final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), bars.top, v.getPaddingRight(),
                    v.getPaddingBottom());
            bottomInset = bars.bottom;
            // the strip Android keeps for its own gestures (swipe home / switch apps):
            // the seek bar has to sit above it to be draggable
            gestureInset = insets.getInsets(
                    WindowInsetsCompat.Type.mandatorySystemGestures()).bottom;
            if (adapter != null) {
                adapter.notifyItemRangeChanged(0, items.size(), "insets");
            }
            return insets;
        });

        query = pendingQuery == null || pendingQuery.trim().isEmpty()
                ? DEFAULT_QUERY : pendingQuery;
        if (pendingItems != null) {
            for (final StreamInfoItem item : pendingItems) {
                if (seenUrls.add(item.getUrl())) {
                    items.add(item);
                }
            }
        }
        pendingItems = null;
        pendingQuery = null;

        historyManager = new HistoryRecordManager(this);
        pauseMainPlayer();
        setUpPlayer();

        adapter = new ShortsAdapter();
        pager.setAdapter(adapter);
        pager.setOffscreenPageLimit(1);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(final int position) {
                if (currentPosition != RecyclerView.NO_POSITION && position != currentPosition) {
                    pager.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                playAt(position);
                if (position >= items.size() - LOAD_AHEAD) {
                    loadMore();
                }
            }
        });

        findViewById(R.id.shortsShowButton).setOnClickListener(v -> showHiddenShorts());
        if (shortsHiddenBySettings()) {
            firstLoad.setVisibility(View.GONE);
            findViewById(R.id.shortsHidden).setVisibility(View.VISIBLE);
        } else if (items.isEmpty()) {
            loadMore();
        } else {
            firstLoad.setVisibility(View.GONE);
            if (items.size() <= LOAD_AHEAD) {
                loadMore();
            }
        }
    }

    /** The "Filter short videos" setting drops every Short from results, emptying this feed. */
    private boolean shortsHiddenBySettings() {
        return PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(getString(R.string.filter_shorts_key), false);
    }

    private void showHiddenShorts() {
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putBoolean(getString(R.string.filter_shorts_key), false).apply();
        ServiceHelper.initServices(this);
        findViewById(R.id.shortsHidden).setVisibility(View.GONE);
        firstLoad.setVisibility(View.VISIBLE);
        loadMore();
    }

    private void pauseMainPlayer() {
        final Player mainPlayer = PlayerHolder.getInstance().getPlayer();
        if (mainPlayer != null && mainPlayer.isPlaying()) {
            mainPlayer.pause();
        }
    }

    private void setUpPlayer() {
        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setRepeatMode(com.google.android.exoplayer2.Player.REPEAT_MODE_ONE);
        player.addListener(new com.google.android.exoplayer2.Player.Listener() {
            @Override
            public void onVideoSizeChanged(@NonNull final VideoSize size) {
                if (currentHolder != null && size.height > 0) {
                    currentHolder.frame.setAspectRatio(
                            size.width * size.pixelWidthHeightRatio / size.height);
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                if (currentInfo != null && recordedPosition != currentPosition) {
                    recordedPosition = currentPosition;
                    disposables.add(historyManager.onViewed(currentInfo)
                            .onErrorComplete().subscribe());
                }
                if (currentHolder != null) {
                    currentHolder.thumb.animate().alpha(0f).setDuration(180).start();
                }
            }

            @Override
            public void onPlaybackStateChanged(final int state) {
                if (currentHolder != null) {
                    currentHolder.loading.setVisibility(
                            state == com.google.android.exoplayer2.Player.STATE_BUFFERING
                                    ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onPlayerError(@NonNull final PlaybackException error) {
                if (currentHolder != null) {
                    currentHolder.loading.setVisibility(View.GONE);
                }
                // Skip a Short that cannot be played rather than stopping the feed.
                if (currentPosition + 1 < items.size()) {
                    pager.setCurrentItem(currentPosition + 1, true);
                }
            }
        });

        final PlayerDataSource dataSource = new PlayerDataSource(this,
                DownloaderImpl.USER_AGENT, new DefaultBandwidthMeter.Builder(this).build());
        resolver = new VideoPlaybackResolver(this, dataSource,
                new PlayerQualityResolver(this, () -> true));
    }

    /** Move the player to the Short at {@code position} and start it. */
    private void playAt(final int position) {
        if (position == currentPosition) {
            return;
        }
        if (currentHolder != null) {
            currentHolder.thumb.animate().cancel();
            currentHolder.thumb.setAlpha(1f);
            currentHolder.progress.setProgress(0);
            currentHolder.loading.setVisibility(View.GONE);
            currentHolder.paused.setAlpha(0f);
        }
        currentPosition = position;
        currentInfo = null;
        currentHolder = null;
        userPaused = false;
        if (currentLoad != null) {
            currentLoad.dispose();
        }
        player.stop();
        player.clearMediaItems();
        attachWhenReady(position, 0);

        final StreamInfoItem item = items.get(position);
        currentLoad = ExtractorHelper.getStreamInfo(serviceId, item.getUrl(), false)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(info -> {
                    if (position != currentPosition) {
                        return;
                    }
                    currentInfo = info;
                    if (currentHolder != null) {
                        currentHolder.bindInfo(info);
                    }
                    final MediaSource source = resolver.resolve(info);
                    if (source == null) {
                        skipBroken();
                        return;
                    }
                    player.setMediaSource(source);
                    player.prepare();
                    player.setPlayWhenReady(!userPaused);
                    prefetch(position + 1);
                }, error -> {
                    if (position == currentPosition) {
                        skipBroken();
                    }
                });
        disposables.add(currentLoad);
    }

    private void skipBroken() {
        if (currentHolder != null) {
            currentHolder.loading.setVisibility(View.GONE);
        }
        if (currentPosition + 1 < items.size()) {
            pager.setCurrentItem(currentPosition + 1, true);
        }
    }

    /** The page may not be laid out yet when it is selected: wait a few frames for it. */
    private void attachWhenReady(final int position, final int attempt) {
        if (position != currentPosition) {
            return;
        }
        final RecyclerView list = (RecyclerView) pager.getChildAt(0);
        final RecyclerView.ViewHolder vh = list.findViewHolderForAdapterPosition(position);
        if (vh instanceof ShortHolder) {
            currentHolder = (ShortHolder) vh;
            player.setVideoTextureView(currentHolder.texture);
            currentHolder.loading.setVisibility(View.VISIBLE);
            if (currentInfo != null) {
                currentHolder.bindInfo(currentInfo);
            }
        } else if (attempt < 30) {
            pager.postOnAnimation(() -> attachWhenReady(position, attempt + 1));
        }
    }

    /** Warm the cache with the next Short's details so it starts sooner. */
    private void prefetch(final int position) {
        if (position < items.size()) {
            disposables.add(ExtractorHelper.getStreamInfo(serviceId,
                            items.get(position).getUrl(), false)
                    .subscribeOn(Schedulers.io())
                    .subscribe(info -> { }, error -> { }));
        }
    }

    private void loadMore() {
        if (loadingMore || (searchStarted && !Page.isValid(nextPage))) {
            return;
        }
        loadingMore = true;
        final Disposable d;
        if (!searchStarted) {
            d = Single.defer(() -> ExtractorHelper.searchFor(serviceId, query,
                            shortsFilter(), Collections.emptyList()))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(info -> onMoreItems(info.getRelatedItems(), info.getNextPage()),
                            this::onLoadError);
        } else {
            d = Single.defer(() -> ExtractorHelper.getMoreSearchItems(serviceId, query,
                            shortsFilter(), Collections.emptyList(), nextPage))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(page -> onMoreItems(page.getItems(), page.getNextPage()),
                            this::onLoadError);
        }
        disposables.add(d);
    }

    /** Search YouTube's Shorts type; "all" (whose results hold Shorts shelves) as a fallback. */
    private List<FilterItem> shortsFilter() throws ExtractionException {
        final SearchQueryHandlerFactory factory = NewPipe.getService(serviceId)
                .getSearchQHFactory();
        for (int id = 0; id < 32; id++) {
            final FilterItem item = factory.getFilterItem(id);
            if (item != null && "shorts".equals(item.getName())) {
                return Collections.singletonList(item);
            }
        }
        return Collections.singletonList(factory.getFilterItem(0));
    }

    private void onMoreItems(final List<? extends InfoItem> found, @Nullable final Page next) {
        searchStarted = true;
        loadingMore = false;
        nextPage = next;
        final int before = items.size();
        for (final InfoItem item : found) {
            if (item instanceof StreamInfoItem
                    && ((StreamInfoItem) item).isShortFormContent()
                    && seenUrls.add(item.getUrl())) {
                items.add((StreamInfoItem) item);
            }
        }
        final int added = items.size() - before;
        if (added > 0) {
            emptyPagesInRow = 0;
            adapter.notifyItemRangeInserted(before, added);
        } else {
            emptyPagesInRow++;
        }
        firstLoad.setVisibility(View.GONE);
        if (items.isEmpty() && (emptyPagesInRow >= MAX_EMPTY_PAGES || !Page.isValid(next))) {
            emptyText.setVisibility(View.VISIBLE);
            return;
        }
        if (before == 0 && added > 0) {
            playAt(0);
        }
        if (added == 0 && emptyPagesInRow < MAX_EMPTY_PAGES) {
            loadMore();
        } else if (currentPosition >= items.size() - LOAD_AHEAD) {
            loadMore();
        }
    }

    private void onLoadError(final Throwable error) {
        loadingMore = false;
        firstLoad.setVisibility(View.GONE);
        if (items.isEmpty()) {
            emptyText.setVisibility(View.VISIBLE);
        }
    }

    private void togglePause(@NonNull final ShortHolder holder) {
        if (holder != currentHolder) {
            return;
        }
        userPaused = player.getPlayWhenReady();
        player.setPlayWhenReady(!userPaused);
        holder.paused.setImageResource(userPaused ? R.drawable.ic_play_arrow : R.drawable.ic_pause);
        holder.paused.animate().cancel();
        holder.paused.setScaleX(0.7f);
        holder.paused.setScaleY(0.7f);
        holder.paused.setAlpha(1f);
        holder.paused.animate().scaleX(1f).scaleY(1f).setDuration(160).withEndAction(() -> {
            if (!userPaused) {
                holder.paused.animate().alpha(0f).setStartDelay(250).setDuration(200).start();
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (player != null && !userPaused) {
            player.setPlayWhenReady(true);
        }
        handler.post(progressTicker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) {
            player.setPlayWhenReady(false);
        }
        handler.removeCallbacks(progressTicker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        disposables.dispose();
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private final class ShortsAdapter extends RecyclerView.Adapter<ShortHolder> {
        @NonNull
        @Override
        public ShortHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                              final int viewType) {
            return new ShortHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.playt_short_page, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull final ShortHolder holder, final int position) {
            holder.bind(items.get(position));
        }

        @Override
        public void onBindViewHolder(@NonNull final ShortHolder holder, final int position,
                                     @NonNull final List<Object> payloads) {
            if (payloads.contains("insets")) {
                holder.applyInsets();
            } else {
                super.onBindViewHolder(holder, position, payloads);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private final class ShortHolder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final AspectRatioFrameLayout frame;
        final TextureView texture;
        final ImageView paused;
        final ProgressBar loading;
        final SeekBar progress;
        final TextView seekTime;
        /** The user is dragging the seek bar: playback updates leave it alone. */
        boolean seeking;
        final ImageView avatar;
        final TextView uploader;
        final TextView title;
        final View actions;
        final View info;
        @Nullable
        StreamInfoItem item;
        @Nullable
        String uploaderUrl;

        @SuppressWarnings("ClickableViewAccessibility")
        ShortHolder(@NonNull final View v) {
            super(v);
            thumb = v.findViewById(R.id.shortThumb);
            frame = v.findViewById(R.id.shortFrame);
            texture = v.findViewById(R.id.shortTexture);
            paused = v.findViewById(R.id.shortPaused);
            loading = v.findViewById(R.id.shortLoading);
            progress = v.findViewById(R.id.shortProgress);
            seekTime = v.findViewById(R.id.shortSeekTime);
            progress.getThumb().mutate().setAlpha(0);
            progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onStartTrackingTouch(final SeekBar bar) {
                    seeking = true;
                    bar.getThumb().setAlpha(255);
                    seekTime.setVisibility(View.VISIBLE);
                    showSeekTime(bar.getProgress());
                }

                @Override
                public void onProgressChanged(final SeekBar bar, final int value,
                                              final boolean fromUser) {
                    if (fromUser) {
                        showSeekTime(value);
                    }
                }

                @Override
                public void onStopTrackingTouch(final SeekBar bar) {
                    seeking = false;
                    bar.getThumb().setAlpha(0);
                    seekTime.setVisibility(View.GONE);
                    if (player != null && ShortHolder.this == currentHolder) {
                        final long duration = player.getDuration();
                        if (duration > 0) {
                            player.seekTo(duration * bar.getProgress() / 1000);
                        }
                    }
                }
            });
            avatar = v.findViewById(R.id.shortAvatar);
            uploader = v.findViewById(R.id.shortUploader);
            title = v.findViewById(R.id.shortTitle);
            actions = v.findViewById(R.id.shortActions);
            info = (View) title.getParent();
            frame.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

            final GestureDetector taps = new GestureDetector(v.getContext(),
                    new GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onDown(@NonNull final MotionEvent e) {
                            return true;
                        }

                        @Override
                        public boolean onSingleTapUp(@NonNull final MotionEvent e) {
                            togglePause(ShortHolder.this);
                            return true;
                        }
                    });
            v.setOnTouchListener((view, event) -> taps.onTouchEvent(event));
            v.setContentDescription(getString(R.string.pause));
            v.setOnClickListener(view -> togglePause(this));

            v.findViewById(R.id.shortShare).setOnClickListener(view -> {
                if (item != null) {
                    ShareUtils.shareText(ShortsActivity.this, item.getName(), item.getUrl());
                }
            });
            v.findViewById(R.id.shortSave).setOnClickListener(view -> {
                if (currentInfo != null && this == currentHolder) {
                    disposables.add(PlaylistDialog.createCorrespondingDialog(
                            ShortsActivity.this,
                            Collections.singletonList(new StreamEntity(currentInfo)),
                            dialog -> dialog.show(getSupportFragmentManager(), "shorts")));
                }
            });
            v.findViewById(R.id.shortOpen).setOnClickListener(view -> {
                if (item != null) {
                    NavigationHelper.openVideoDetail(ShortsActivity.this, item.getServiceId(),
                            item.getUrl(), item.getName(), null, false);
                    finish();
                }
            });
            v.findViewById(R.id.shortChannel).setOnClickListener(view -> {
                if (uploaderUrl != null) {
                    NavigationHelper.openChannelFragmentUsingIntent(ShortsActivity.this,
                            serviceId, uploaderUrl, uploader.getText().toString());
                }
            });
        }

        void bind(@NonNull final StreamInfoItem newItem) {
            item = newItem;
            uploaderUrl = newItem.getUploaderUrl();
            thumb.animate().cancel();
            thumb.setAlpha(1f);
            progress.setProgress(0);
            seeking = false;
            seekTime.setVisibility(View.GONE);
            paused.setAlpha(0f);
            loading.setVisibility(View.GONE);
            title.setText(newItem.getName());
            final String name = newItem.getUploaderName();
            // Search results label every Short "YouTube Shorts"; the real channel comes later.
            uploader.setText("YouTube Shorts".equals(name) ? "" : name);
            avatar.setImageDrawable(null);
            if (newItem.getUploaderAvatarUrl() != null) {
                PicassoHelper.loadAvatar(newItem.getUploaderAvatarUrl()).into(avatar);
            }
            PicassoHelper.loadThumbnail(newItem.getThumbnailUrl()).into(thumb);
            applyInsets();
        }

        void bindInfo(@NonNull final StreamInfo streamInfo) {
            uploader.setText(streamInfo.getUploaderName());
            uploaderUrl = streamInfo.getUploaderUrl();
            if (streamInfo.getUploaderAvatarUrl() != null) {
                PicassoHelper.loadAvatar(streamInfo.getUploaderAvatarUrl()).into(avatar);
            }
        }

        /** "0:12 / 0:45" for seek bar position {@code value} (0..1000). */
        private void showSeekTime(final int value) {
            final long duration = player != null && ShortHolder.this == currentHolder
                    ? player.getDuration() : 0;
            if (duration <= 0) {
                seekTime.setText("");
                return;
            }
            seekTime.setText(clock(duration * value / 1000) + " / " + clock(duration));
        }

        private String clock(final long ms) {
            final long s = ms / 1000;
            return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
        }

        void applyInsets() {
            // its whole touch area above the system gesture strip, so dragging seeks
            setBottomMargin(progress, Math.max(bottomInset, gestureInset));
            final int above = Math.max(bottomInset, gestureInset);
            setBottomMargin(info, dp(36) + above);
            setBottomMargin(actions, dp(104) + above);
        }

        private void setBottomMargin(final View view, final int margin) {
            final ViewGroup.MarginLayoutParams lp =
                    (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            if (lp.bottomMargin != margin) {
                lp.bottomMargin = margin;
                view.setLayoutParams(lp);
            }
        }

        private int dp(final int value) {
            return Math.round(value * getResources().getDisplayMetrics().density);
        }
    }
}
