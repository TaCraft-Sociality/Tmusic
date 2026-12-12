package com.tcs.tmusic.core.room.agent;

/**
 * Core-level hook for notifying clients that the shared playlist / audit queue
 * changed. Each platform registers its own broadcast implementation at startup.
 */
public final class ServerMusicNetworkAudit {

    private static Runnable NOTIFIER = () -> {};

    public static void setNotifier(Runnable notifier) {
        NOTIFIER = notifier == null ? () -> {} : notifier;
    }

    public static void notifyAuditListeners() {
        NOTIFIER.run();
    }
}
