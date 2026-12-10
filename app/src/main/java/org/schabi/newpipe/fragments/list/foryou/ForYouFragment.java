package org.schabi.newpipe.fragments.list.foryou;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.history.model.SearchHistoryEntry;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.ListInfo;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.search.filter.FilterItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.ServiceHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * "For you": videos found again for what was searched for in the app, newest searches first.
 *
 * <p>Each page searches a few past queries and interleaves their videos, so one topic does not
 * fill the screen. With no search history the page simply stays empty; nothing is made up.</p>
 */
public class ForYouFragment extends BaseListInfoFragment<StreamInfoItem, ListInfo<StreamInfoItem>> {
    private static final String URL = "playt://for-you";
    /** past searches looked at in all */
    private static final int MAX_QUERIES = 30;
    /** searches per page */
    private static final int QUERIES_PER_PAGE = 3;
    /** videos kept per search per page, so each topic gets a fair share */
    private static final int ITEMS_PER_QUERY = 8;

    /** queries in the order they are used; read once per (re)load */
    private final List<String> queries = new ArrayList<>();
    /** videos already shown, so a video found by two searches shows once */
    private final Set<String> seen = new HashSet<>();

    public ForYouFragment() {
        super(UserAction.SEARCHED);
    }

    @NonNull
    public static ForYouFragment getInstance(final Context context) {
        final ForYouFragment f = new ForYouFragment();
        f.setInitialData(ServiceHelper.getSelectedServiceId(context), URL,
                context.getString(R.string.playt_for_you));
        return f;
    }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (url == null || url.isEmpty()) {
            setInitialData(ServiceHelper.getSelectedServiceId(requireContext()), URL,
                    getString(R.string.playt_for_you));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (useAsFrontPage && activity != null) {
            setTitle(getString(R.string.playt_for_you));
        }
        final boolean otherService =
                serviceId != ServiceHelper.getSelectedServiceId(requireContext());
        // an empty page costs one database read to check again
        final boolean wasEmpty = currentInfo != null && currentInfo.getRelatedItems().isEmpty();
        if (otherService || wasEmpty) {
            // a service switch, or the first searches made since the page was empty
            serviceId = ServiceHelper.getSelectedServiceId(requireContext());
            if (currentWorker != null) {
                currentWorker.dispose();
            }
            reloadContent();
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_for_you, container, false);
    }

    // ------------------------------------------------------------------ loading

    @Override
    protected Single<ListInfo<StreamInfoItem>> loadResult(final boolean forceLoad) {
        final Context context = requireContext().getApplicationContext();
        final int service = serviceId;
        final String title = getString(R.string.playt_for_you);
        return Single.fromCallable(() -> {
            final List<String> found = pastSearches(context, service);
            synchronized (queries) {
                queries.clear();
                queries.addAll(found);
                seen.clear();
            }
            return found;
        }).flatMap(found -> {
            final ListInfo<StreamInfoItem> info = new ForYouInfo(service, title);
            if (found.isEmpty()) {
                // nothing searched yet: an honest empty page
                info.setRelatedItems(Collections.emptyList());
                info.setNextPage(null);
                return Single.just(info);
            }
            return loadBatch(0).map(page -> {
                info.setRelatedItems(page.getItems());
                info.setNextPage(page.getNextPage());
                return info;
            });
        });
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        int batch = 0;
        if (currentNextPage != null && currentNextPage.getId() != null) {
            try {
                batch = Integer.parseInt(currentNextPage.getId());
            } catch (final NumberFormatException ignored) {
                batch = 0;
            }
        }
        return loadBatch(batch);
    }

    /** Search the queries of one page at once and interleave their videos. */
    private Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadBatch(final int batch) {
        final int service = serviceId;
        final List<String> mine;
        final boolean more;
        synchronized (queries) {
            final int from = Math.min(queries.size(), batch * QUERIES_PER_PAGE);
            final int to = Math.min(queries.size(), from + QUERIES_PER_PAGE);
            mine = new ArrayList<>(queries.subList(from, to));
            more = to < queries.size();
        }
        final Page next = more ? new Page(URL, String.valueOf(batch + 1)) : null;
        if (mine.isEmpty()) {
            return Single.just(new ListExtractor.InfoItemsPage<>(
                    Collections.<StreamInfoItem>emptyList(), next, Collections.emptyList()));
        }
        final List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        final List<Single<List<StreamInfoItem>>> searches = new ArrayList<>();
        for (final String q : mine) {
            searches.add(Single.defer(() -> ExtractorHelper.searchFor(service, q,
                            videosFilter(service), Collections.emptyList()))
                    .subscribeOn(Schedulers.io())
                    .map(ForYouFragment::videosOf)
                    .onErrorReturn(e -> {
                        errors.add(e);
                        return Collections.emptyList();
                    }));
        }
        return Single.zip(searches, results -> {
            final List<StreamInfoItem> out = new ArrayList<>();
            for (int i = 0; i < ITEMS_PER_QUERY; i++) {
                for (final Object r : results) {
                    @SuppressWarnings("unchecked")
                    final List<StreamInfoItem> list = (List<StreamInfoItem>) r;
                    if (i < list.size()) {
                        final StreamInfoItem item = list.get(i);
                        synchronized (queries) {
                            if (seen.add(item.getUrl())) {
                                out.add(item);
                            }
                        }
                    }
                }
            }
            // only report errors when they left the page empty: one failed topic is no matter
            return new ListExtractor.InfoItemsPage<>(out, next,
                    out.isEmpty() ? new ArrayList<>(errors) : Collections.emptyList());
        });
    }

    @NonNull
    private static List<StreamInfoItem> videosOf(@NonNull final SearchInfo info) {
        final List<StreamInfoItem> videos = new ArrayList<>();
        for (final InfoItem item : info.getRelatedItems()) {
            if (item instanceof StreamInfoItem
                    && !((StreamInfoItem) item).isShortFormContent()
                    && videos.size() < ITEMS_PER_QUERY) {
                videos.add((StreamInfoItem) item);
            }
        }
        return videos;
    }

    /** Distinct past searches on this service, newest first. */
    @NonNull
    private static List<String> pastSearches(final Context context, final int service) {
        final List<SearchHistoryEntry> entries = NewPipeDatabase.getInstance(context)
                .searchHistoryDAO().listByService(service).blockingFirst();
        final LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (final SearchHistoryEntry e : entries) {
            final String q = e.getSearch() == null ? "" : e.getSearch().trim();
            if (!q.isEmpty()) {
                unique.add(q.toLowerCase());
            }
            if (unique.size() >= MAX_QUERIES) {
                break;
            }
        }
        return new ArrayList<>(unique);
    }

    /** The service's "videos" search type, or its first type when it has none. */
    @NonNull
    private static List<FilterItem> videosFilter(final int service) throws ExtractionException {
        final SearchQueryHandlerFactory factory = NewPipe.getService(service).getSearchQHFactory();
        for (int id = 0; id < 32; id++) {
            final FilterItem item = factory.getFilterItem(id);
            if (item != null && "videos".equals(item.getName())) {
                return Collections.singletonList(item);
            }
        }
        return Collections.singletonList(factory.getFilterItem(0));
    }

    /** The feed as a list page: no real URL behind it. */
    private static final class ForYouInfo extends ListInfo<StreamInfoItem> {
        private static final long serialVersionUID = 1L;

        ForYouInfo(final int service, final String title) {
            super(service, URL, URL, URL, title, Collections.emptyList(),
                    Collections.emptyList());
        }
    }

    @Override
    protected boolean supportsMultiSelect() {
        return true;
    }
}
