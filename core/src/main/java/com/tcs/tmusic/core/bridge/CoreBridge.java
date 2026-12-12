package com.tcs.tmusic.core.bridge;

import com.tcs.tmusic.core.network.SyncRecord;
import com.tcs.tmusic.core.player.MusicPlayerState;

public interface CoreBridge {

    // Common
    String getTranslatable(String key, Object... args);

    // Client
    void setClientClipboard(String text);

    String getClientPlayerName();

    void sendMessageToClientPlayer(String message, boolean overlay);

    SyncRecord<MusicPlayerState> getCurrentPlayerState();

    default void sendTranslatableToClientPlayer(String key, boolean overlay, Object... args) {
        sendMessageToClientPlayer(getTranslatable(key, args), overlay);
    }
}
