package com.tcs.tmusic.network;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import com.tcs.tmusic.ConcertoServer;
import com.tcs.tmusic.bridge.MinecraftServerBridge;
import com.tcs.tmusic.command.ConcertoServerCommand;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.http.ServerMusicSearch;
import com.tcs.tmusic.core.music.meta.music.MusicMetaData;
import com.tcs.tmusic.core.network.MusicSearchPacket;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.network.room.MusicRoomManager;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.util.CommandUtil;

import java.util.*;

public class ServerMusicNetworkHandler {

    public static final int WAIT_LIST_MAX_SIZE = 300;

    public static void register(MinecraftServerBridge bridge) {
        bridge.registerServerPayloadReceiver(ConcertoPayload.ID, ConcertoPayload.CODEC, ServerMusicNetworkHandler::generalReceiver);
    }

    public static Map<UUID, MusicDataPacket> WAIT_AUDITION = new HashMap<>();

    public static void removeFirst() {
        Iterator<Map.Entry<UUID, MusicDataPacket>> iterator = WAIT_AUDITION.entrySet().iterator();
        if (!iterator.hasNext()) return;
        Map.Entry<UUID, MusicDataPacket> entry = iterator.next();
        sendS2CAuditionSyncData(entry.getKey(), entry.getValue(), true);
        iterator.remove();
    }

    public static void generalReceiver(ConcertoPayload payload, MinecraftServerBridge.NetworkingContext context) {
        switch (payload.channel) {
            case MUSIC_DATA -> musicDataReceiver(payload, context);
            case MUSIC_ROOM -> MusicRoomManager.serverReceiver(payload, context);
            case MUSIC_AGENT -> ServerMusicAgentManager.serverReceiver(payload, context);
            case SEARCH -> searchReceiver(payload, context.player());
            case FREE_TIME -> freeTimeReceiver(payload, context.player());
        }
    }

    /** Handles a client PAGE request by returning only that page of tracks. */
    public static void freeTimeReceiver(ConcertoPayload payload, ServerPlayer player) {
        com.tcs.tmusic.core.network.FreeTimePacket.Request request =
                com.tcs.tmusic.core.network.FreeTimePacket.decodeRequest(payload.string);
        if (request == null || !com.tcs.tmusic.core.network.FreeTimePacket.PAGE.equals(request.command())) return;
        ConcertoRunner.run(() -> {
            int[] p = com.tcs.tmusic.core.network.FreeTimePacket.parsePage(request.payload());
            String scope = com.tcs.tmusic.core.network.FreeTimePacket.parseScope(request.payload());
            com.google.gson.JsonObject page = com.tcs.tmusic.core.http.FreeTimeMusicService.buildPage(p[0], p[1], scope);
            net.minecraft.server.permissions.Permission auditPerm =
                    new net.minecraft.server.permissions.Permission.HasCommandLevel(net.minecraft.server.permissions.PermissionLevel.GAMEMASTERS);
            boolean op = player.permissions().hasPermission(auditPerm);
            page.addProperty("canAudit", op || com.tcs.tmusic.core.http.PermService.hasVerify(player.getUUID()));
            page.addProperty("canBan", op || com.tcs.tmusic.core.http.PermService.hasBan(player.getUUID()));
            ConcertoServer.getBridge().sendPayload(player, new ConcertoPayload(ConcertoPayload.Channel.FREE_TIME,
                    com.tcs.tmusic.core.network.FreeTimePacket.encodePageResponse(request.requestId(), page)));
        });
    }

    /** Sends a lightweight refresh hint (clients re-request their page). */
    public static void sendS2CFreeTime(ServerPlayer player) {
        ConcertoServer.getBridge().sendPayload(player,
                new ConcertoPayload(ConcertoPayload.Channel.FREE_TIME,
                        com.tcs.tmusic.core.network.FreeTimePacket.REFRESH));
    }

    /** Broadcasts a refresh hint to the given players. */
    public static void broadcastFreeTime(Iterable<ServerPlayer> players) {
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.FREE_TIME,
                com.tcs.tmusic.core.network.FreeTimePacket.REFRESH);
        for (ServerPlayer player : players) {
            ConcertoServer.getBridge().sendPayload(player, payload);
        }
    }

    public static void searchReceiver(ConcertoPayload payload, ServerPlayer player) {
        MusicSearchPacket.Request request = MusicSearchPacket.decodeRequest(payload.string);
        if (request == null) return;
        final String requestId = request.requestId();
        ConcertoRunner.run(() -> {
            com.google.gson.JsonArray result = new com.google.gson.JsonArray();
            try {
                result = ServerMusicSearch.search(request.type(), request.keyword(), request.page());
            } catch (Exception e) {
                ConcertoServer.LOGGER.warn("Server-side search failed: {}", e.getMessage());
            }
            try {
                ConcertoServer.getBridge().sendPayload(player,
                        new ConcertoPayload(ConcertoPayload.Channel.SEARCH,
                                MusicSearchPacket.encodeResponse(requestId, result)));
            } catch (Exception e) {
                ConcertoServer.LOGGER.warn("Failed to send search result to {}: {}", player.getName().getString(), e.getMessage());
            }
        });
    }

    public static void passAudition(@Nullable Player auditor, UUID uuid) {
        if (WAIT_AUDITION.containsKey(uuid)) {
            MusicDataPacket packet = WAIT_AUDITION.get(uuid);
            WAIT_AUDITION.remove(uuid);
            boolean success = sendS2CMusicData(packet, true);
            if (auditor != null) {
                if (success) {
                    auditor.sendSystemMessage(Component.translatable("tmusic.audit.pass", packet.from, packet.music.getMeta().title()));
                } else {
                    auditor.sendSystemMessage(Component.translatable("tmusic.share.s2c_failed", uuid.toString()));
                }
                ConcertoServer.LOGGER.info("Auditor {} passed request from {}: {} to {}",
                        auditor.getName().getString(), packet.from, packet.music.getMeta().title(), packet.to);
            }
            ConcertoServer.LOGGER.info("Auditor ??? passed request from {}: {} to {}",
                    packet.from, packet.music.getMeta().title(), packet.to);
            sendS2CAuditionSyncData(uuid, packet, true);
        } else if (auditor != null) {
            auditor.sendSystemMessage(Component.translatable("tmusic.audit.uuid_not_found"));
        }
    }

    public static void rejectAll(@Nullable Player auditor) {
        WAIT_AUDITION.forEach((uuid, packet) -> {
            Player player = packet.server.getPlayerList().getPlayerByName(packet.from);
            String title = packet.music.getMeta().title();
            if (player != null)
                player.sendSystemMessage(Component.translatable("tmusic.share.rejected", title));
        });
        WAIT_AUDITION.clear();
        if (auditor != null)
            auditor.sendSystemMessage(Component.translatable("tmusic.audit.reject", "ALL", "ALL"));
        ConcertoServer.LOGGER.info("Auditor {} rejected all request", auditor == null ? "?" : auditor.getName().getString());
    }

    public static void rejectAudition(@Nullable Player auditor, UUID uuid) {
        if (WAIT_AUDITION.containsKey(uuid)) {
            MusicDataPacket packet = WAIT_AUDITION.get(uuid);
            WAIT_AUDITION.remove(uuid);
            Player player = packet.server.getPlayerList().getPlayerByName(packet.from);
            String title = packet.music.getMeta().title();
            if (player != null)
                player.sendSystemMessage(Component.translatable("tmusic.share.rejected", title));
            if (auditor != null) auditor.sendSystemMessage(Component.translatable(
                    "tmusic.audit.reject", player == null ? "an unknown player" : player.getName().getString(), title));
            ConcertoServer.LOGGER.info("Auditor {} rejected request from {}: {} to {}",
                    auditor == null ? "???" : auditor.getName().getString(), packet.from, title, packet.to);
            sendS2CAuditionSyncData(uuid, packet, true);
        } else if (auditor != null) {
            auditor.sendSystemMessage(Component.translatable("tmusic.audit.uuid_not_found"));
        }
    }

    public static void sendAuditionSyncPacket(UUID uuid, ServerPlayer player, MusicDataPacket packet, boolean isDelete) {
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.AUDITION_SYNC, (isDelete ? "DEL;" : "ADD;") + uuid + ";" +
                (isDelete ? "QwQ" : Objects.requireNonNull(MusicJsonParsers.to(packet.music)).toString()));
        ConcertoServer.getBridge().sendPayload(player, payload);
    }

    public static void sendS2CAuditionSyncData(UUID uuid, MusicDataPacket packet, boolean isDelete) {
        PlayerList playerManager = packet.server.getPlayerList();
        Permission permission = new Permission.HasCommandLevel(packet.server.operatorUserPermissions().level());
        for (ServerPlayer player : playerManager.getPlayers()) {
            if (player.permissions().hasPermission(permission)) {
                sendAuditionSyncPacket(uuid, player, packet, isDelete);
            }
        }
    }

    public static void sendS2CAllAuditionData(ServerPlayer player) {
        WAIT_AUDITION.forEach((uuid, packet) -> sendAuditionSyncPacket(uuid, player, packet, false));
    }

    public static void sendS2CPresetRadiosPacket(ServerPlayer player) {
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.PRESET_RADIOS,
                PresetPlaylistsConfig.PRESET_RADIOS.toString());
        ConcertoServer.getBridge().sendPayload(player, payload);
    }

    public static boolean sendS2CMusicData(MusicDataPacket packet, boolean audit) {
        if (!packet.isS2C) {
            throw new RuntimeException("Not an S2C music data packet");
        } else if (packet.server == null || !packet.server.isRunning()) {
            throw new RuntimeException("Server not found or not running");
        }
        ConcertoPayload payload = packet.toPacket();
        PlayerList playerManager = packet.server.getPlayerList();
        ConcertoServer.LOGGER.info("Trying to send music request to {}", packet.to);
        if (packet.to.equals("@a")) {
            playerManager.getPlayers().forEach(serverPlayer ->
                    ConcertoServer.getBridge().sendPayload(serverPlayer, payload));
        } else {
            ServerPlayer target = playerManager.getPlayerByName(packet.to);
            ServerPlayer from = playerManager.getPlayerByName(packet.from);
            if (target == null) {
                if (from != null) {
                    from.sendSystemMessage(Component.translatable("tmusic.share.s2c_player_not_found", packet.to));
                }
                ConcertoServer.LOGGER.warn("Target not found, failed to send.");
                return false;
            } else {
                ConcertoServer.getBridge().sendPayload(target, payload);
                if (audit && from != null) {
                    from.sendSystemMessage(Component.translatable("tmusic.share.audition_passed",
                            packet.to, packet.music.getMeta().title()));
                }
            }
        }
        ConcertoServer.LOGGER.info("Successfully.");
        return true;
    }

    public static void musicDataReceiver(ConcertoPayload payload, MinecraftServerBridge.NetworkingContext context) {
        ServerPlayer player = context.player();
        MinecraftServer server = context.server();
        try {
            MusicDataPacket packet = MusicDataPacket.fromPacket(payload, false);
            if (packet != null && packet.music != null && server != null) {
                PlayerList playerManager = server.getPlayerList();
                if (!playerExist(playerManager, packet.to)) {
                    player.sendSystemMessage(Component.translatable("tmusic.share.c2s_player_not_found", packet.to));
                    ConcertoServer.LOGGER.info("Received a music request from {} to an unknown player", player.getName().getString());
                } else {
                    packet.from = player.getName().getString();
                    packet.isS2C = true;
                    packet.server = server;
                    boolean audit = ServerConfig.INSTANCE.options.auditionRequired && packet.to.equals("@a");
                    boolean success = true;
                    if (audit) {
                        UUID uuid = UUID.randomUUID();
                        Permission permission = new Permission.HasCommandLevel(packet.server.operatorUserPermissions().level());
                        for (ServerPlayer player1 : playerManager.getPlayers()) {
                            if (player1.permissions().hasPermission(permission)) {
                                player1.sendSystemMessage(CommandUtil.PAGE_SPLIT);
                                player1.sendSystemMessage(ConcertoServerCommand.chatMessageBuilder(
                                        uuid, packet.from, packet.music.getMeta().title()
                                ));
                                player1.sendSystemMessage(CommandUtil.PAGE_SPLIT);
                                sendAuditionSyncPacket(uuid, player1, packet, false);
                            }
                        }
                        WAIT_AUDITION.put(uuid, packet);
                        if (WAIT_AUDITION.size() > WAIT_LIST_MAX_SIZE) {
                            removeFirst();
                        }
                    } else {
                        success = sendS2CMusicData(packet, false);
                    }
                    player.sendSystemMessage(Component.translatable("tmusic.share." + (success ? "success" : "failed")
                            + (audit ? "_audit" : ""), packet.music.getMeta().title()));
                    MusicMetaData meta = packet.music.getMeta();
                    ConcertoServer.LOGGER.info("Received a music request {} - {} from {} to {}",
                            meta.getSource(), meta.title(), player.getName().getString(), packet.to);
                }
            } else {
                player.sendSystemMessage(Component.translatable("tmusic.share.error"));
                ConcertoServer.LOGGER.warn("Received an unknown music data packet from {}", player.getName().getString());
            }
        } catch (Exception e) {
            ConcertoServer.LOGGER.warn("Received an unsafe music data packet from {}", player.getName().getString());
            // Ignore unsafe music
        }
    }

    public static void playerJoinHandshake(ServerPlayer player) {
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.HANDSHAKE,
                ConcertoPayload.HANDSHAKE_STRING + "CallJoin:" + player.getName().getString());
        ConcertoServer.getBridge().sendPayload(player, payload);
        sendS2CAllAuditionData(player);
        sendS2CPresetRadiosPacket(player);
        sendS2CFreeTime(player);
        // Everyone joins the server-wide music room by default.
        if (ServerMusicAgent.INSTANCE != null) ServerMusicAgent.INSTANCE.autoJoin(player.getName().getString());
    }

    public static boolean playerExist(PlayerList manager, String name) {
        return name.equals("@a") || (manager.getPlayerByName(name) != null);
    }
}
