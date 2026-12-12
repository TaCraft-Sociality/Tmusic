package com.tcs.tmusic.velocity.bridge;

import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.bridge.CoreBridge;
import com.tcs.tmusic.core.network.SyncRecord;
import com.tcs.tmusic.core.player.MusicPlayerState;
import com.tcs.tmusic.velocity.util.I18n;

public class CoreBridgeImpl implements CoreBridge {

    @Override
    public String getTranslatable(String key, Object... args) {
        return I18n.get(key, args);
    }

    @Override
    public void setClientClipboard(String text) {
        Concerto.getLogger().error("Calling client function!");
        throw new UnsupportedOperationException();
    }

    @Override
    public String getClientPlayerName() {
        Concerto.getLogger().error("Calling client function!");
        throw new UnsupportedOperationException();
    }

    @Override
    public void sendMessageToClientPlayer(String message, boolean overlay) {
        Concerto.getLogger().info("[player message] " + message);
    }

    @Override
    public SyncRecord<MusicPlayerState> getCurrentPlayerState() {
        Concerto.getLogger().error("Calling client function!");
        throw new UnsupportedOperationException();
    }
}
