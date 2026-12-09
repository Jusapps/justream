package org.schabi.newpipe.extractor.services.youtube;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.AntiBotLoginRequiredException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;
import org.schabi.newpipe.extractor.exceptions.LiveNotStartException;
import org.schabi.newpipe.extractor.exceptions.PrivateContentException;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YoutubePlayerClientFallbackTest {

    @AfterEach
    void restore() {
        YoutubePlayerClientFallback.setEnabled(true);
    }

    @Test
    void chosenClientFirstThenTheOthers() {
        assertEquals(Arrays.asList("mweb", "visionos", "tv_samsung"),
                YoutubePlayerClientFallback.getAttemptOrder("mweb", false));
        assertEquals(Arrays.asList("tv_samsung", "visionos", "mweb"),
                YoutubePlayerClientFallback.getAttemptOrder("tv_samsung", false));
        assertEquals(Arrays.asList("visionos", "mweb", "tv_samsung"),
                YoutubePlayerClientFallback.getAttemptOrder(null, false));
    }

    @Test
    void loggedInOrDisabledStaysOnChosenClient() {
        assertEquals(Collections.singletonList("mweb"),
                YoutubePlayerClientFallback.getAttemptOrder("mweb", true));
        YoutubePlayerClientFallback.setEnabled(false);
        assertEquals(Collections.singletonList("visionos"),
                YoutubePlayerClientFallback.getAttemptOrder("visionos", false));
    }

    @Test
    void retriesBlocksAndClientProblems() {
        assertTrue(YoutubePlayerClientFallback.isRetryable(
                new AntiBotLoginRequiredException(0, "Sign in to confirm you're not a bot")));
        assertTrue(YoutubePlayerClientFallback.isRetryable(
                new ExtractionException("YouTube streaming data is missing")));
        assertTrue(YoutubePlayerClientFallback.isRetryable(new IOException("reset")));
        assertTrue(YoutubePlayerClientFallback.isRetryable(
                new AgeRestrictedContentException("age-restricted")));
        assertTrue(YoutubePlayerClientFallback.isRetryable(
                new ContentNotAvailableException("Playback on other websites has been disabled")));
        assertTrue(YoutubePlayerClientFallback.isRetryable(
                new ContentNotAvailableException("Sign in to confirm your age")));
    }

    @Test
    void doesNotRetryWhenTheVideoItselfIsUnavailable() {
        assertFalse(YoutubePlayerClientFallback.isRetryable(null));
        assertFalse(YoutubePlayerClientFallback.isRetryable(
                new PrivateContentException("This video is private")));
        assertFalse(YoutubePlayerClientFallback.isRetryable(
                new GeographicRestrictionException("not available in your country")));
        assertFalse(YoutubePlayerClientFallback.isRetryable(
                new LiveNotStartException("This live event will begin in 2 hours")));
        assertFalse(YoutubePlayerClientFallback.isRetryable(
                new ContentNotAvailableException("Video unavailable")));
        assertFalse(YoutubePlayerClientFallback.isRetryable(new ContentNotAvailableException(
                "This video is no longer available, see the channel page for a message")));
    }
}
