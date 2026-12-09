package org.schabi.newpipe;

/**
 * Settings that make PlaYt behave as its own app rather than as PipePipe.
 */
public final class PlaYtConfig {
    /**
     * PipePipe's update checker, announcements, changelog and donation prompts all point at
     * PipePipe's GitHub and its developer. PlaYt has no release feed of its own yet, so they stay
     * off; otherwise PlaYt would offer PipePipe builds as "updates".
     */
    public static final boolean UPSTREAM_PROMPTS = false;

    private PlaYtConfig() {
    }
}
