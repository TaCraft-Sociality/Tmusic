package com.tcs.tmusic.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import org.slf4j.Logger;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.velocity.bridge.CoreBridgeImpl;
import com.tcs.tmusic.velocity.bridge.LoggerImpl;
import com.tcs.tmusic.velocity.command.ConcertoServerCommand;
import com.tcs.tmusic.velocity.network.ConcertoPayload;
import com.tcs.tmusic.velocity.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.velocity.network.room.MusicRoomManager;
import com.tcs.tmusic.velocity.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.velocity.util.I18n;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class ConcertoVelocityPlugin {

    public static Logger LOGGER;
    public static final CoreBridgeImpl CORE_BRIDGE = new CoreBridgeImpl();
    public static final LoggerImpl.Factory LOGGER_FACTORY = new LoggerImpl.Factory();
    public static ConcertoVelocityPlugin INSTANCE;

    private final ProxyServer server;

    @Inject
    public ConcertoVelocityPlugin(ProxyServer server, Logger logger) {
        this.server = server;
        LOGGER = logger;
        INSTANCE = this;
    }

    public ProxyServer getServer() {
        return this.server;
    }

    private CommandMeta commandMeta;

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        // PlugManX reload: restore the async pool closed by a previous shutdown.
        ConcertoRunner.ensureRunning();
        Concerto.registerCoreBridge(CORE_BRIDGE, LOGGER_FACTORY);

        CommandManager commandManager = this.server.getCommandManager();
        // Idempotent registration: unregister any leftover command/channel from a
        // previous load so a hot reload never duplicates or throws.
        if (this.commandMeta != null) {
            try { commandManager.unregister(this.commandMeta); } catch (Exception ignored) {}
        }
        this.commandMeta = commandManager.metaBuilder("tmusic-server")
                .plugin(this)
                .build();
        commandManager.register(this.commandMeta, ConcertoServerCommand.build(this.server));

        try { this.server.getChannelRegistrar().unregister(ConcertoPayload.CHANNEL); } catch (Exception ignored) {}
        this.server.getChannelRegistrar().register(ConcertoPayload.CHANNEL);

        // Tear down any agent left by a previous load before creating a fresh one.
        if (ServerMusicAgent.INSTANCE != null) {
            try { ServerMusicAgent.INSTANCE.dispose(); } catch (Exception ignored) {}
            ServerMusicAgent.INSTANCE = null;
        }
        MusicRoom.ROOMS.clear();
        ServerMusicAgentManager.init();
        ConcertoRunner.run(ConcertoVelocityPlugin::reload);

        ClassLoader classLoader = this.getClass().getClassLoader();
        I18n.INSTANCE.loadFile(Locale.ENGLISH, classLoader.getResourceAsStream("assets/tmusic/lang/en_us.json"));
        I18n.INSTANCE.loadFile(Locale.SIMPLIFIED_CHINESE, classLoader.getResourceAsStream("assets/tmusic/lang/zh_cn.json"));
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        cleanup();
    }

    /** Releases all plugin-held resources; safe to call more than once. */
    private void cleanup() {
        if (this.commandMeta != null) {
            try { this.server.getCommandManager().unregister(this.commandMeta); } catch (Exception ignored) {}
            this.commandMeta = null;
        }
        try { this.server.getChannelRegistrar().unregister(ConcertoPayload.CHANNEL); } catch (Exception ignored) {}
        MusicRoom.ROOMS.clear();
        if (ServerMusicAgent.INSTANCE != null) {
            try { ServerMusicAgent.INSTANCE.dispose(); } catch (Exception ignored) {}
            ServerMusicAgent.INSTANCE = null;
        }
        ConcertoRunner.shutdown();
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        // Only send the initial join handshake & agent invite when the player first connects to the proxy.
        // Switching between backend sub-servers keeps the client's Concerto state intact.
        if (event.getPreviousServer() != null) return;

        Player player = event.getPlayer();
        this.server.getScheduler()
                .buildTask(this, () -> {
                    if (player.isActive()) {
                        ServerMusicNetworkHandler.playerJoinHandshake(player);
                    }
                })
                .delay(3, TimeUnit.SECONDS)
                .schedule();
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        MusicRoom.serverOnPlayerDisconnect(event.getPlayer().getUsername(), MusicRoomManager.createServerBridge());
    }

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!event.getIdentifier().equals(ConcertoPayload.CHANNEL)) return;
        // Consume concerto:main messages at the proxy so they are not forwarded to backend servers
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (!(event.getSource() instanceof Player player)) return;

        try {
            ConcertoPayload payload = ConcertoPayload.decode(event.getData());
            ServerMusicNetworkHandler.generalReceiver(payload, player);
        } catch (Exception e) {
            LOGGER.warn("Failed to decode Concerto payload from {}", player.getUsername(), e);
        }
    }

    public static void reload() {
        ServerConfig.INSTANCE.readOptions();
        ServerConfig.INSTANCE.options.kuGouMusicLite = ServerConfig.INSTANCE.options.kuGouMusicLite;
        ServerConfig.INSTANCE.options.neteaseApiServer = ServerConfig.INSTANCE.options.neteaseApiServer;
        PresetPlaylistsConfig.PRESET_RADIOS.read();
        NeteaseCloudApiClient.INSTANCE.readCookie();
        QQMusicApiClient.INSTANCE.readCookie();
        KuGouMusicApiClient.INSTANCE.readCookie();
        com.tcs.tmusic.core.room.agent.ServerMusicAgent.autoStartIfEnabled();
    }
}
