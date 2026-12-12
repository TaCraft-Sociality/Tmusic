package com.tcs.tmusic.velocity.network.room;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.velocity.ConcertoVelocityPlugin;
import com.tcs.tmusic.velocity.network.ConcertoPayload;
import com.tcs.tmusic.velocity.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.velocity.util.ComponentUtil;

public class MusicRoomManager {

    private static ProxyServer server() {
        return ConcertoVelocityPlugin.INSTANCE.getServer();
    }

    public static void serverSender(String command, String payloadString, Player player) {
        if (player == null) return;
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.MUSIC_ROOM, command + ":" + payloadString);
        ServerMusicNetworkHandler.sendPluginMessage(player, payload);
    }

    public static MusicRoom.ServerNetworkBridge createServerBridge() {
        return new MusicRoom.ServerNetworkBridge() {
            @Override
            public void sendMessage(String targetPlayer, String translationKey, Object... args) {
                server().getPlayer(targetPlayer).ifPresent(p ->
                        p.sendMessage(ComponentUtil.translatable(translationKey, args)));
            }

            @Override
            public void sendRoomCommand(String targetPlayer, MusicRoom.Command command, String payload) {
                server().getPlayer(targetPlayer).ifPresent(p -> serverSender(command.name(), payload, p));
            }

            @Override
            public boolean hasExternalPermission(String player, int level) {
                return server().getPlayer(player)
                        .map(p -> p.hasPermission("tmusic.room.create"))
                        .orElse(false);
            }
        };
    }

    public static void serverReceiver(ConcertoPayload payload, Player player) {
        String[] args = payload.string.split(":", 3);
        if (args.length != 3) {
            ConcertoVelocityPlugin.LOGGER.error("Invalid arguments for server receiver: {}", payload.string);
            return;
        }

        MusicRoom.handleServerCommand(args[0], args[1], args[2], player.getUsername(), createServerBridge());
    }
}
