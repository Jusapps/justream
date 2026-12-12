package org.schabi.newpipe;

/**
 * Settings that make this fork behave as its own app rather than as PipePipe.
 */
public final class AppConfig {
    /**
     * PipePipe's update checker, announcements, changelog and donation prompts all point at
     * PipePipe's GitHub and its developer. This fork has no release feed of its own yet, so they stay
     * off; otherwise the app would offer PipePipe builds as "updates".
     */
    public static final boolean UPSTREAM_PROMPTS = false;

    /**
     * The app's own update file (see updates/UpdateFeed.kt), one per app id on the same site.
     * A static file uploaded with each release: nothing is pushed from a server.
     */
    public static final String UPDATE_FEED_URL =
            "https://libreda.cc/check-updates/" + BuildConfig.APPLICATION_ID + ".json";

    private AppConfig() {
    }
}
