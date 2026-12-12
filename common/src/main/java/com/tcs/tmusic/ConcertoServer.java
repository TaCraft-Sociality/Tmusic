package com.tcs.tmusic;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.tcs.tmusic.bridge.CoreBridgeImpl;
import com.tcs.tmusic.bridge.LoggerImpl;
import com.tcs.tmusic.bridge.MinecraftServerBridge;
import com.tcs.tmusic.command.ConcertoServerCommand;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.network.ServerMusicNetworkHandler;

public class ConcertoServer {

    public static Logger LOGGER = LoggerFactory.getLogger("ConcertoServer");
    public static final CoreBridgeImpl CORE_BRIDGE = new CoreBridgeImpl();
    public static final LoggerImpl.Factory LOGGER_FACTORY = new LoggerImpl.Factory();

    private static MinecraftServerBridge BRIDGE;

    public static MinecraftServerBridge getBridge() {
        if (BRIDGE == null)
            throw new NullPointerException("Bridge not initialized yet");
        return BRIDGE;
    }

    public static void initializeServer(MinecraftServerBridge bridge) {
        BRIDGE = bridge;

        Concerto.registerCoreBridge(CORE_BRIDGE, LOGGER_FACTORY);

        bridge.registerCommand(ConcertoServerCommand::register);
        ServerMusicNetworkHandler.register(bridge);

        bridge.registerResourceReloadListener(
                Identifier.fromNamespaceAndPath(Concerto.MOD_ID, "music"),
                manager -> ConcertoRunner.run(ConcertoServer::reload)
        );
    }

    public static void reload() {
        ServerConfig.INSTANCE.readOptions();
        if (getBridge().isDedicatedServer()) {
            // 只在专用服务器同步配置
            ServerConfig.INSTANCE.options.kuGouMusicLite = ServerConfig.INSTANCE.options.kuGouMusicLite;
            ServerConfig.INSTANCE.options.neteaseApiServer = ServerConfig.INSTANCE.options.neteaseApiServer;
        }
        PresetPlaylistsConfig.PRESET_RADIOS.read();
        NeteaseCloudApiClient.INSTANCE.readCookie();
        QQMusicApiClient.INSTANCE.readCookie();
        KuGouMusicApiClient.INSTANCE.readCookie();
        com.tcs.tmusic.core.room.agent.ServerMusicAgent.autoStartIfEnabled();
    }
}
