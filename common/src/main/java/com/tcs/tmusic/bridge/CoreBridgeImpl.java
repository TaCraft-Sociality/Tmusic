package com.tcs.tmusic.bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.ConcertoServer;
import com.tcs.tmusic.core.bridge.CoreBridge;
import com.tcs.tmusic.core.network.SyncRecord;
import com.tcs.tmusic.core.player.MusicPlayerState;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;

public class CoreBridgeImpl implements CoreBridge {

    private static volatile boolean clientAccessEnabled;

    /** Called by the platform client bootstrap after client classes are available. */
    public static void enableClientAccess() {
        clientAccessEnabled = true;
    }

    @Override
    public String getTranslatable(String key, Object... args) {
        return com.tcs.tmusic.core.util.ServerLang.translate(key, args);
    }

    @Override
    public void setClientClipboard(String text) {
        if (clientAccessEnabled) ClientAccess.setClipboard(text);
    }

    @Override
    public String getClientPlayerName() {
        return clientAccessEnabled ? ClientAccess.getPlayerName() : null;
    }

    @Override
    public void sendMessageToClientPlayer(String message, boolean overlay) {
        if (clientAccessEnabled) {
            ClientAccess.sendMessage(message, overlay);
        } else {
            ConcertoServer.LOGGER.info("[Message] {}", message);
        }
    }

    @Override
    public SyncRecord<MusicPlayerState> getCurrentPlayerState() {
        return MusicRoom.CLIENT_ROOM != null ? MusicRoom.CLIENT_ROOM.clientState : null;
    }

    @Override
    public void reportPlaybackFailure() {
        if (clientAccessEnabled) ServerMusicAgentManager.clientReportPlaybackFailure();
    }

    private static class ClientAccess {
        static void setClipboard(String text) {
            Minecraft.getInstance().keyboardHandler.setClipboard(text);
        }

        static String getPlayerName() {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null ? player.getName().getString() : null;
        }

        static void sendMessage(String message, boolean overlay) {
            Minecraft.getInstance().execute(() -> {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null) {
                    player.sendSystemMessage(Component.literal(message));
                }
            });
        }
    }
}
