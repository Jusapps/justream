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
import java.util.List;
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
        return order;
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
