package com.tcs.tmusic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.tcs.tmusic.bridge.ConcertoEventListeners;
import com.tcs.tmusic.bridge.CoreBridgeImpl;
import com.tcs.tmusic.bridge.MinecraftClientBridge;
import com.tcs.tmusic.command.MusicCommand;
import com.tcs.tmusic.command.ShareMusicCommand;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.config.ClientConfig;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.core.player.MusicPlayer;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.network.ClientMusicNetworkHandler;
import com.tcs.tmusic.util.ConcertoHotkeys;
import com.tcs.tmusic.util.ConcertoOptions;

import java.util.List;

public class ConcertoClient {

    public static final Logger LOGGER = LoggerFactory.getLogger("ConcertoClient");

    public static void syncPlayerVolume() {
        try {
            Minecraft client = Minecraft.getInstance();
            Options options = client.options;
            double volume = Math.clamp(ClientConfig.INSTANCE.options.playerVolume, 0.0, 1.0);
            if (ClientConfig.INSTANCE.options.playerVolumeFollowsMaster) {
                volume *= options.getSoundSourceVolume(SoundSource.MASTER);
            }
            if (ClientConfig.INSTANCE.options.muteAgentMusic) volume = 0.0;
            MusicPlayer.INSTANCE.setGain(volume);
        } catch (NullPointerException ignore) {
        }
    }

    public static boolean serverAvailable = false;

    public static List<Playlist> presetRadios = List.of();
    /** Server-pushed global free-time (idle) playlist, read-only on the client. */
    public static com.google.gson.JsonArray freeTimePlaylist = new com.google.gson.JsonArray();

    public static boolean isServerAvailable() {
        return serverAvailable || !ClientConfig.INSTANCE.options.handshakeRequired ||
                Minecraft.getInstance().isLocalServer();
    }

    private static MinecraftClientBridge BRIDGE;

    public static MinecraftClientBridge getBridge() {
        if (BRIDGE == null)
            throw new NullPointerException("Bridge not initialized yet");
        return BRIDGE;
    }

    public static void initializeClient(MinecraftClientBridge bridge) {
        BRIDGE = bridge;
        CoreBridgeImpl.enableClientAccess();

        ConcertoEventListeners.registerClientListeners();

        bridge.registerClientCommand(MusicCommand::register);
        bridge.registerClientCommand(ShareMusicCommand::register);

        bridge.registerResourceReloadListener(
                Identifier.fromNamespaceAndPath(Concerto.MOD_ID, "music"),
                manager -> ConcertoRunner.run(() -> {
                    ClientConfig.INSTANCE.readOptions();
                    ConcertoOptions.INSTANCE.readOptions();
                    // Local platform login has been removed: the client no longer
                    // refreshes login state or cookies. Search/playback is proxied
                    // by the server.
                })
        );

        ClientMusicNetworkHandler.register(bridge);
        ConcertoHotkeys.register(bridge);
    }
}
