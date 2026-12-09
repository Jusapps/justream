package org.schabi.newpipe.extractor.exceptions;

/**
 * YouTube answered a search with its "Something went wrong / Try again" box instead of results.
 * This is not "nothing found": the same search works later or from another network. YouTube
 * does this mostly to requests from VPN and datacenter addresses.
 */
public class SearchUnavailableException extends ExtractionException {
    public SearchUnavailableException(final String message) {
        super(message);
    }
}
