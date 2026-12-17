package com.tcs.tmusic.network.room;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.ConcertoServer;
import com.tcs.tmusic.bridge.MinecraftServerBridge;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.player.MusicPlayerHandler;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.network.ConcertoPayload;
import com.tcs.tmusic.util.CommandUtil;
import com.tcs.tmusic.util.ComponentUtil;

public class ServerMusicAgentManager {

    public static void sendVote2Member(ServerPlayer player) {
        player.sendSystemMessage(CommandUtil.PAGE_SPLIT);
        player.sendSystemMessage(Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.agent.vote"))
                .append(Component.literal("  ["))
                .append(Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.accept")).setStyle(
                        ComponentUtil.getRunCommandStyle("/music agent vote true").withColor(ChatFormatting.GREEN)))
                .append(Component.literal("]"))
                .append(Component.literal("  ["))
                .append(Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.reject")).setStyle(
                        ComponentUtil.getRunCommandStyle("/music agent vote false").withColor(ChatFormatting.RED)))
                .append(Component.literal("]")));
        player.sendSystemMessage(CommandUtil.PAGE_SPLIT);
    }

    public static void serverReceiver(ConcertoPayload payload, MinecraftServerBridge.NetworkingContext context) {
        ServerPlayer player = context.player();
        String[] args = payload.string.split(":", 2);
        if (args.length != 2) {
            ConcertoServer.LOGGER.error("Invalid arguments for server receiver: {}", payload);
            return;
        }

        ServerMusicAgent.handleServerCommand(args[0], args[1], player.getName().getString());
    }

    public static final ServerMusicAgent.ClientNetworkBridge CLIENT_BRIDGE = (command, payload) ->
            ConcertoClient.getBridge().sendPayload(new ConcertoPayload(ConcertoPayload.Channel.MUSIC_AGENT, command.name() + ":" + payload));

    public static void clientJoin() {
        MusicRoomManager.clientJoin(ServerMusicAgent.ROOM_UUID.toString());
    }

    public static void clientQuit() {
        MusicRoomManager.clientQuit();
    }

    public static void clientNewVote() {
        ServerMusicAgent.clientNewVote(CLIENT_BRIDGE);
    }

    public static void clientVote(boolean vote) {
        ServerMusicAgent.clientVote(CLIENT_BRIDGE, vote);
    }

    public static boolean clientAddCurrentMusic() {
        if (MusicPlayerHandler.INSTANCE.getCurrentMusic() != null) {
            clientAddMusic(MusicPlayerHandler.INSTANCE.getCurrentMusic());
            return true;
        }
        return false;
    }

    public static void clientAddMusic(Music music) {
        ServerMusicAgent.clientAddMusic(CLIENT_BRIDGE, music);
    }

    public static void clientSubmitShare(Music music) {
        ServerMusicAgent.clientSubmitShare(CLIENT_BRIDGE, music);
    }

    public static void clientAudit(boolean approve, String pendingId) {
        ServerMusicAgent.clientAudit(CLIENT_BRIDGE, approve, pendingId);
    }

    public static void clientRemoveShared(int index) {
        ServerMusicAgent.clientRemoveShared(CLIENT_BRIDGE, index);
    }

    public static void clientClearShared() {
        ServerMusicAgent.clientClearShared(CLIENT_BRIDGE);
    }

    public static void clientBan(String player, boolean ban) {
        ServerMusicAgent.clientBan(CLIENT_BRIDGE, player, ban);
    }

    /**
     * The local player failed to play the current track in a server-managed
     * room. Report the exact track UUID so the server only skips if its own
     * index still points at that track (guards against stale/duplicate reports).
     */
    public static void clientReportPlaybackFailure() {
        if (com.tcs.tmusic.core.room.MusicRoom.CLIENT_ROOM == null) return;
        com.tcs.tmusic.core.network.SyncRecord<com.tcs.tmusic.core.player.MusicPlayerState> state =
                com.tcs.tmusic.core.room.MusicRoom.CLIENT_ROOM.clientState;
        if (state == null || state.get() == null || state.get().currentIndex == null) return;
        ServerMusicAgent.clientReportPlaybackFailure(CLIENT_BRIDGE, state.get().currentIndex.toString());
    }

    public static void init(MinecraftServer server) {
        ServerMusicAgent.init(new ServerMusicAgent.ServerNetworkBridge() {
            @Override
            public void serverSendVoteRequest(String playerName) {
                ServerPlayer entity = server.getPlayerList().getPlayerByName(playerName);
                if (entity != null) sendVote2Member(entity);
            }

            @Override
            public boolean hasAuditPermission(String playerName) {
                ServerPlayer entity = server.getPlayerList().getPlayerByName(playerName);
                if (entity == null) return false;
                if (com.tcs.tmusic.core.http.PermService.hasVerify(entity.getUUID())) return true;
                net.minecraft.server.permissions.Permission perm =
                        new net.minecraft.server.permissions.Permission.HasCommandLevel(net.minecraft.server.permissions.PermissionLevel.GAMEMASTERS);
                return entity.permissions().hasPermission(perm);
            }

            @Override
            public boolean hasBanPermission(String playerName) {
                ServerPlayer entity = server.getPlayerList().getPlayerByName(playerName);
                if (entity == null) return false;
                if (com.tcs.tmusic.core.http.PermService.hasBan(entity.getUUID())) return true;
                net.minecraft.server.permissions.Permission perm =
                        new net.minecraft.server.permissions.Permission.HasCommandLevel(net.minecraft.server.permissions.PermissionLevel.GAMEMASTERS);
                return entity.permissions().hasPermission(perm);
            }
        }, MusicRoomManager.createServerBridge(server));
        com.tcs.tmusic.core.http.ShareAuditService.load();
        com.tcs.tmusic.core.http.BanService.load();
        com.tcs.tmusic.core.http.PermService.load();
        com.tcs.tmusic.core.http.FreeTimeMusicService.startAutoRefresh();
        com.tcs.tmusic.core.room.agent.ServerMusicNetworkAudit.setNotifier(
                () -> broadcastFreeTimeAll(server));
    }

    private static void broadcastFreeTimeAll(MinecraftServer server) {
        ConcertoPayload payload = new ConcertoPayload(ConcertoPayload.Channel.FREE_TIME,
                com.tcs.tmusic.core.network.FreeTimePacket.REFRESH);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ConcertoServer.getBridge().sendPayload(p, payload);
        }
    }
}
