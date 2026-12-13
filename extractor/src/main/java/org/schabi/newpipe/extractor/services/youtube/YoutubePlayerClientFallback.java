package org.schabi.newpipe.extractor.services.youtube;

import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.AntiBotException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;
import org.schabi.newpipe.extractor.exceptions.LiveNotStartException;
import org.schabi.newpipe.extractor.exceptions.PaidContentException;
import org.schabi.newpipe.extractor.exceptions.PrivateContentException;
import org.schabi.newpipe.extractor.exceptions.VideoNotReleaseException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.regex.Pattern;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Decides which InnerTube player clients to try for a video, and whether a failure from one
 * client is worth retrying with the next.
 *
 * <p>
 * YouTube often blocks or degrades a single client (bot checks, missing streaming data,
 * client-specific playback restrictions) while others keep working. Trying the user's chosen
 * client first and then the others turns most of those outages into a short delay instead of
 * a failed video.
 * </p>
 */
public final class YoutubePlayerClientFallback {

    /** Clients in the order they are tried after the user's chosen one. */
    private static final List<String> FALLBACK_ORDER =
            Collections.unmodifiableList(java.util.Arrays.asList(
                    "visionos", "mweb", "tv_samsung"));

    /** "age" as a word (age-restricted, age gate), not inside "message" or "page". */
    private static final Pattern AGE_PATTERN = Pattern.compile("\\bage\\b");

    private static volatile boolean enabled = true;

    /** How long a client stays skipped for a video after its stream links were refused. */
    private static final long AVOID_MS = 60 * 60 * 1000L;
    private static final int MAX_VIDEOS = 64;

    /** The client whose streams were last extracted, per video id. */
    private static final Map<String, String> SERVED = lru();
    /** Clients whose stream links were refused (HTTP 403), per video id, with when that was. */
    private static final Map<String, Avoided> AVOIDED = lru();

    private static final class Avoided {
        final Set<String> clients = new HashSet<>();
        long since;
    }

    private static <V> Map<String, V> lru() {
        return new LinkedHashMap<String, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(final Map.Entry<String, V> eldest) {
                return size() > MAX_VIDEOS;
            }
        };
    }

    private YoutubePlayerClientFallback() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(final boolean enabled) {
        YoutubePlayerClientFallback.enabled = enabled;
    }

    /**
     * @param selectedClient the client chosen in the settings
     * @param loggedIn       whether YouTube account cookies are in use; logged-in sessions stay
     *                       on the chosen client so the account is never sent through others
     * @return the clients to try, the chosen one first
     */
    @Nonnull
    public static List<String> getAttemptOrder(@Nullable final String selectedClient,
                                               final boolean loggedIn) {
        return getAttemptOrder(selectedClient, loggedIn, null);
    }

    /**
     * As {@link #getAttemptOrder(String, boolean)}, leaving out the clients whose stream links
     * for this video were refused lately ({@link #avoidServedClient(String)}), unless that
     * would leave none.
     */
    @Nonnull
    public static List<String> getAttemptOrder(@Nullable final String selectedClient,
                                               final boolean loggedIn,
                                               @Nullable final String videoId) {
        final List<String> order = new ArrayList<>();
        order.add(selectedClient == null ? FALLBACK_ORDER.get(0) : selectedClient);
        if (loggedIn || !enabled) {
            return order;
        }
        for (final String client : FALLBACK_ORDER) {
            if (!order.contains(client)) {
                order.add(client);
            }
        }
        final Set<String> avoided = avoidedFor(videoId);
        if (!avoided.isEmpty() && !avoided.containsAll(order)) {
            order.removeAll(avoided);
        }
        return order;
    }

    /** Notes which client the streams of a video were extracted with. */
    public static void recordServed(@Nullable final String videoId, @Nonnull final String client) {
        if (videoId == null) {
            return;
        }
        synchronized (SERVED) {
            SERVED.put(videoId, client);
        }
    }

    /**
     * Skips, for a while, the client the video's streams were last extracted with: call it when
     * YouTube refused that client's stream links (HTTP 403), before extracting again.
     *
     * @return whether another client is left to try
     */
    public static boolean avoidServedClient(@Nullable final String videoId) {
        if (videoId == null || !enabled) {
            return false;
        }
        final String served;
        synchronized (SERVED) {
            served = SERVED.get(videoId);
        }
        if (served == null) {
            return false;
        }
        final Set<String> avoided;
        synchronized (AVOIDED) {
            Avoided entry = AVOIDED.get(videoId);
            if (entry == null || System.currentTimeMillis() - entry.since > AVOID_MS) {
                entry = new Avoided();
                AVOIDED.put(videoId, entry);
            }
            entry.clients.add(served);
            entry.since = System.currentTimeMillis();
            avoided = new HashSet<>(entry.clients);
        }
        for (final String client : FALLBACK_ORDER) {
            if (!avoided.contains(client)) {
                return true;
            }
        }
        return false;
    }

    @Nonnull
    private static Set<String> avoidedFor(@Nullable final String videoId) {
        if (videoId == null) {
            return Collections.emptySet();
        }
        synchronized (AVOIDED) {
            final Avoided entry = AVOIDED.get(videoId);
            if (entry == null || System.currentTimeMillis() - entry.since > AVOID_MS) {
                return Collections.emptySet();
            }
            return new HashSet<>(entry.clients);
        }
    }

    /**
     * @return whether another client might succeed where this one failed: true for bot checks,
     * network and parsing errors and client-specific restrictions; false when the video itself
     * is unavailable (private, removed, region-locked, paid, not started yet)
     */
    public static boolean isRetryable(@Nullable final Throwable failure) {
        if (failure == null) {
            return false;
        }
        if (failure instanceof AntiBotException) {
            return true;
        }
        if (failure instanceof GeographicRestrictionException
                || failure instanceof LiveNotStartException
                || failure instanceof VideoNotReleaseException
                || failure instanceof PrivateContentException
                || failure instanceof PaidContentException) {
            return false;
        }
        if (failure instanceof AgeRestrictedContentException) {
            // Some clients (TV, embedded) are allowed to play age-gated videos.
            return true;
        }
        if (failure instanceof ContentNotAvailableException) {
            return isClientSpecificRestriction(failure.getMessage());
        }
        return true;
    }

    private static boolean isClientSpecificRestriction(@Nullable final String message) {
        if (message == null) {
            return false;
        }
        final String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("sign in")
                || AGE_PATTERN.matcher(lower).find()
                || lower.contains("inappropriate")
                || lower.contains("this app")
                || lower.contains("this client")
                || lower.contains("other websites")
                || lower.contains("playback on");
    }
}
