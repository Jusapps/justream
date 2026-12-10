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

    private AppConfig() {
    }
}
