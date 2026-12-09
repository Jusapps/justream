package org.schabi.newpipe.extractor.services.youtube;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.search.filter.FilterItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Manual probe: runs real YouTube searches. Enabled only with -Dplayt.probe=true. */
class PlaytSearchProbeTest {
    static final class UrlDownloader extends Downloader {
        @Override
        public Response execute(final Request request) throws java.io.IOException {
            final HttpURLConnection c = (HttpURLConnection) new URL(request.url()).openConnection();
            c.setRequestMethod(request.httpMethod());
            c.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0");
            for (final Map.Entry<String, List<String>> h : request.headers().entrySet()) {
                for (final String v : h.getValue()) {
                    c.addRequestProperty(h.getKey(), v);
                }
            }
            if (request.dataToSend() != null) {
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(request.dataToSend());
                }
            }
            final int code = c.getResponseCode();
            final InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (in != null) {
                in.transferTo(bytes);
            }
            final byte[] raw = bytes.toByteArray();
            return new Response(code, c.getResponseMessage(), c.getHeaderFields(),
                    new String(raw, StandardCharsets.UTF_8), raw, c.getURL().toString());
        }

        @Override
        public CancellableCall executeAsync(final Request request, final AsyncCallback cb) {
            throw new UnsupportedOperationException();
        }
    }

    @Test
    void probe() throws Exception {
        if (!"true".equals(System.getenv("PLAYT_PROBE"))) {
            return;
        }
        final String loc = java.util.Objects.requireNonNullElse(System.getenv("PLAYT_LOC"), "en-US");
        final String[] lc = loc.split("-");
        NewPipe.init(new UrlDownloader(),
                lc[0].equals("zu") ? new org.schabi.newpipe.extractor.localization.Localization("zu")
                        : new org.schabi.newpipe.extractor.localization.Localization(lc[0], lc[1]),
                new org.schabi.newpipe.extractor.localization.ContentCountry(lc[1]));
        System.out.println("PROBE loc=" + loc);
        final var factory = ServiceList.YouTube.getSearchQHFactory();
        for (final String q : java.util.Objects.requireNonNullElse(System.getenv("PLAYT_QUERIES"), "street food").split(",")) {
            for (final int filterId : new int[]{0, 4}) {
                final FilterItem f = factory.getFilterItem(filterId);
                try {
                    final SearchInfo info = SearchInfo.getInfo(ServiceList.YouTube,
                            factory.fromQuery(q, Collections.singletonList(f),
                                    Collections.emptyList()));
                    int shorts = 0;
                    for (final InfoItem i : info.getRelatedItems()) {
                        if (i instanceof StreamInfoItem && ((StreamInfoItem) i).isShortFormContent()) {
                            shorts++;
                        }
                    }
                    System.out.println("PROBE q=" + q + " filter=" + f.getName()
                            + " items=" + info.getRelatedItems().size() + " shorts=" + shorts
                            + " errors=" + info.getErrors().size()
                            + " next=" + (info.getNextPage() != null));
                    for (final Throwable t : info.getErrors()) {
                        System.out.println("PROBE   err " + t);
                    }
                } catch (final Exception e) {
                    System.out.println("PROBE q=" + q + " filter=" + f.getName() + " FAIL " + e);
                    e.printStackTrace(System.out);
                }
            }
        }
    }
}
