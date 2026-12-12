package com.tcs.tmusic.velocity.network.room;

import com.tcs.tmusic.core.config.ServerConfig;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.velocity.ConcertoVelocityPlugin;
import com.tcs.tmusic.velocity.network.ConcertoPayload;
import com.tcs.tmusic.velocity.util.ComponentUtil;

public class ServerMusicAgentManager {

    public static void sendVote2Member(Player player) {
        player.sendMessage(ComponentUtil.PAGE_SPLIT);
        player.sendMessage(Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.agent.vote"))
                .append(Component.text("  ["))
                .append(Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.accept"))
                        .clickEvent(ClickEvent.runCommand("/music agent vote true"))
                        .color(TextColor.color(5635925)))
                .append(Component.text("]"))
                .append(Component.text("  ["))
                .append(Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.reject"))
                        .clickEvent(ClickEvent.runCommand("/music agent vote false"))
                        .color(TextColor.color(16733525)))
                .append(Component.text("]")));
        player.sendMessage(ComponentUtil.PAGE_SPLIT);
    }

    /** Moderation permission: OP / permission node / UUID whitelist. */
    public static boolean canAudit(Player player) {
        if (player == null) return false;
        if (com.tcs.tmusic.core.http.PermService.hasVerify(player.getUniqueId())) return true;
        String raw = com.tcs.tmusic.core.config.ServerConfig.INSTANCE.options.moderationPermission;
        String perm = (raw == null || raw.isEmpty()) ? "music.admin" : raw;
        return player.hasPermission(perm);
    }

    public static boolean canBan(Player player) {
        if (player == null) return false;
        if (com.tcs.tmusic.core.http.PermService.hasBan(player.getUniqueId())) return true;
        String raw = com.tcs.tmusic.core.config.ServerConfig.INSTANCE.options.moderationPermission;
        String perm = (raw == null || raw.isEmpty()) ? "music.admin" : raw;
        return player.hasPermission(perm);
    }

    public static void serverReceiver(ConcertoPayload payload, Player player) {
        String[] args = payload.string.split(":", 2);
        if (args.length != 2) {
            ConcertoVelocityPlugin.LOGGER.error("Invalid arguments for server receiver: {}", payload.string);
            return;
        }

        ServerMusicAgent.handleServerCommand(args[0], args[1], player.getUsername());
    }

    public static void init() {
        ServerMusicAgent.init(new ServerMusicAgent.ServerNetworkBridge() {
            @Override
            public void serverSendVoteRequest(String playerName) {
                ConcertoVelocityPlugin.INSTANCE.getServer().getPlayer(playerName)
                        .ifPresent(ServerMusicAgentManager::sendVote2Member);
            }

            @Override
            public boolean hasAuditPermission(String playerName) {
                return ConcertoVelocityPlugin.INSTANCE.getServer().getPlayer(playerName)
                        .map(ServerMusicAgentManager::canAudit).orElse(false);
            }

            @Override
            public boolean hasBanPermission(String playerName) {
                return ConcertoVelocityPlugin.INSTANCE.getServer().getPlayer(playerName)
                        .map(ServerMusicAgentManager::canBan).orElse(false);
            }
        }, MusicRoomManager.createServerBridge());
        // Load persisted audit queue and wire the notify hook to a full refresh.
        com.tcs.tmusic.core.http.ShareAuditService.load();
        com.tcs.tmusic.core.http.BanService.load();
        com.tcs.tmusic.core.http.PermService.load();
        com.tcs.tmusic.core.http.FreeTimeMusicService.startAutoRefresh();
        com.tcs.tmusic.core.room.agent.ServerMusicNetworkAudit.setNotifier(
                com.tcs.tmusic.velocity.network.ServerMusicNetworkHandler::broadcastFreeTime);
    }
}
