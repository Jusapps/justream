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
     * Where the app's update file is read from (see updates/UpdateFeed.kt), tried in order:
     * the site (one file per app id, e.g. a redirect), then the file attached to the latest
     * GitHub release by release.sh. Nothing is pushed from a server.
     */
    public static final String[] UPDATE_FEED_URLS = {
            "https://libreda.cc/check-updates/" + BuildConfig.APPLICATION_ID + ".json",
            "https://github.com/Jusapps/justream/releases/latest/download/"
                    + BuildConfig.APPLICATION_ID + ".json",
    };

    private AppConfig() {
    }
}
