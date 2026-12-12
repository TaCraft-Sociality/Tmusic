package com.tcs.tmusic.paper;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.paper.network.room.MusicRoomManager;
import com.tcs.tmusic.paper.bridge.CoreBridgeImpl;
import com.tcs.tmusic.paper.bridge.LoggerImpl;
import com.tcs.tmusic.paper.command.ConcertoServerCommand;
import com.tcs.tmusic.paper.network.ConcertoPayload;
import com.tcs.tmusic.paper.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.paper.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.paper.util.I18n;

import java.util.Locale;

public class ConcertoPaperPlugin extends JavaPlugin implements Listener, PluginMessageListener {

    public static Logger LOGGER = LoggerFactory.getLogger("Concerto");
    public static final CoreBridgeImpl CORE_BRIDGE = new CoreBridgeImpl();
    public static final LoggerImpl.Factory LOGGER_FACTORY = new LoggerImpl.Factory();
    public static ConcertoPaperPlugin INSTANCE;

    @Override
    public void onEnable() {
        // PlugManX reload: restore the async pool closed by a previous onDisable.
        ConcertoRunner.ensureRunning();
        Bukkit.getPluginManager().registerEvents(this, this);
        INSTANCE = this;
        Concerto.registerCoreBridge(CORE_BRIDGE, LOGGER_FACTORY);
        this.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                commands -> commands.registrar().register(ConcertoServerCommand.build()));
        Messenger messenger = getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(this, ConcertoPayload.ID);
        messenger.registerIncomingPluginChannel(this, ConcertoPayload.ID, this);
        ServerMusicAgentManager.init();
        ConcertoRunner.run(ConcertoPaperPlugin::reload);
        I18n.INSTANCE.loadFile(Locale.ENGLISH, this.getResource("assets/tmusic/lang/en_us.json"));
        I18n.INSTANCE.loadFile(Locale.SIMPLIFIED_CHINESE, this.getResource("assets/tmusic/lang/zh_cn.json"));
    }

    @Override
    public void onDisable() {
        // Unregister plugin channels so a PlugManX reload doesn't leave stale
        // listeners that duplicate every incoming packet.
        Messenger messenger = getServer().getMessenger();
        messenger.unregisterIncomingPluginChannel(this, ConcertoPayload.ID.toString(), this);
        messenger.unregisterOutgoingPluginChannel(this, ConcertoPayload.ID.toString());

        // Mirrors MinecraftServerMixin.shutdownInject on the modded side: the
        // agent scheduler and the runner pool must not outlive the plugin.
        MusicRoom.ROOMS.clear();
        if (ServerMusicAgent.INSTANCE != null) {
            ServerMusicAgent.INSTANCE.dispose();
            ServerMusicAgent.INSTANCE = null;
        }
        ConcertoRunner.shutdown();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // 3s delay
        Bukkit.getScheduler().runTaskLater(INSTANCE, () -> ServerMusicNetworkHandler.playerJoinHandshake(player), 60L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Mirrors the vanilla PlayerListMixin cleanup: without it, rooms and
        // members of disconnected players lingered forever on Paper
        MusicRoom.serverOnPlayerDisconnect(event.getPlayer().getName(), MusicRoomManager.createServerBridge());
    }

    @Override
    public void onPluginMessageReceived(String channel, @NotNull Player player, byte[] message) {
        if (!channel.equals(ConcertoPayload.ID)) return;
        ConcertoPayload payload = ConcertoPayload.decode(message);
        ServerMusicNetworkHandler.generalReceiver(payload, player);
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
