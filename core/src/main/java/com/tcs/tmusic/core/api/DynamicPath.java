package com.tcs.tmusic.core.api;

import java.util.Map;

public interface DynamicPath {

    record ResolvedPath(String path, boolean trial, long durationSeconds) {
        /** Backwards-compatible constructor: 0 means "use the track metadata duration". */
        public ResolvedPath(String path, boolean trial) {
            this(path, trial, 0L);
        }
    }

    String getLastRawPath();

    String updateRawPath();

    /** Resolves a fresh media URL and any source-specific playback restriction. */
    default ResolvedPath resolvePath() {
        return new ResolvedPath(updateRawPath(), false);
    }

    String getLastSuffix();

    String getLastLyrics();

    String getLastSubLyrics();

    /** Request headers for a refreshed media URL. */
    default Map<String, String> getCustomHeaders() {
        return Map.of();
    }
}
