package com.tcs.tmusic.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import com.tcs.tmusic.bridge.MinecraftClientBridge;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.player.MusicPlayerHandler;
import com.tcs.tmusic.screen.modern.ConcertoWorkspaceScreen;

public class ConcertoHotkeys {

    public static KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Concerto.MOD_ID, "hotkey"));

    public static KeyMapping MAIN_PLAYLIST, INDEX_SCREEN, NEXT_MUSIC;

    public static void register(MinecraftClientBridge bridge) {
        MAIN_PLAYLIST = bridge.registerKeyMapping(new KeyMapping(
                "tmusic.hotkey.main_music_list",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_U,
                CATEGORY
        ));
        INDEX_SCREEN = bridge.registerKeyMapping(new KeyMapping(
                "tmusic.hotkey.index",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_I,
                CATEGORY
        ));
        NEXT_MUSIC = bridge.registerKeyMapping(new KeyMapping(
                "tmusic.screen.next",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_N,
                CATEGORY
        ));
        bridge.registerEndOfTickListener(client -> {
            if (MAIN_PLAYLIST.consumeClick()) {
                // Opens the song-request search (点歌台/搜歌) screen.
                client.gui.setScreen(new ConcertoWorkspaceScreen(ConcertoWorkspaceScreen.WorkspaceTab.ONLINE, null));
            } else if (INDEX_SCREEN.consumeClick()) {
                // "i" key now opens the Now Playing screen.
                client.gui.setScreen(new ConcertoWorkspaceScreen(ConcertoWorkspaceScreen.WorkspaceTab.NOW_PLAYING, null));
            } else if (NEXT_MUSIC.consumeClick()) {
                MusicPlayerHandler.INSTANCE.playNextAsync(1);
            }
        });
    }
}
