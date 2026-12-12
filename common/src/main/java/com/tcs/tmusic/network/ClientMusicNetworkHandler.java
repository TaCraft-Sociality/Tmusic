package com.tcs.tmusic.network;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.bridge.MinecraftClientBridge;
import com.tcs.tmusic.command.ShareMusicCommand;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.config.ClientConfig;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.player.MusicPlayer;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.core.util.JsonUtil;
import com.tcs.tmusic.network.room.MusicRoomManager;
import com.tcs.tmusic.screen.PresetRadiosScreen;
import com.tcs.tmusic.util.CommandUtil;
import com.tcs.tmusic.util.ComponentUtil;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ClientMusicNetworkHandler {

    public static void register(MinecraftClientBridge bridge) {
        bridge.registerClientPayloadReceiver(ConcertoPayload.ID, ConcertoPayload.CODEC, ClientMusicNetworkHandler::generalReceiver);
    }

    public static final Map<UUID, MusicDataPacket> WAIT_CONFIRMATION = new HashMap<>();
    public static final Map<UUID, Music> WAIT_AUDITION = new HashMap<>();

    public static void removeFirst() {
        Iterator<Map.Entry<UUID, MusicDataPacket>> iterator = WAIT_CONFIRMATION.entrySet().iterator();
        if (!iterator.hasNext()) return;
        iterator.next();
        iterator.remove();
    }

    public static void generalReceiver(ConcertoPayload payload) {
        switch (payload.channel) {
            case MUSIC_DATA -> musicDataReceiver(payload);
            case HANDSHAKE -> playerJoinHandshake(payload);
            case AUDITION_SYNC -> auditionDataSyncReceiver(payload);
            case MUSIC_ROOM -> MusicRoomManager.clientReceiver(payload);
            case PRESET_RADIOS -> presetRadiosReceiver(payload);
            case FREE_TIME -> freeTimeReceiver(payload);
        }
    }

    /**
     * Search runs locally (anonymous Netease Cloud API), matching the original
     * fast behaviour. Search results are public metadata and need no login or
     * server round-trip; only playback is shared through the server.
     * The callback always runs on the client thread.
     */
    public static void requestSearch(String type, String keyword, int page,
                                     java.util.function.Consumer<com.google.gson.JsonArray> callback) {
        com.tcs.tmusic.core.util.ConcertoRunner.run(() -> {
            com.google.gson.JsonArray array =
                    com.tcs.tmusic.core.http.ServerMusicSearch.search(type, keyword, page);
            Minecraft.getInstance().execute(() -> callback.accept(array));
        });
    }

    // ---- Free-time playlist (server-wide idle music, paged on demand) ----

    private static final Map<String, java.util.function.Consumer<com.google.gson.JsonObject>> FREE_TIME_CALLBACKS =
            new ConcurrentHashMap<>();
    private static java.util.function.Consumer<com.google.gson.JsonObject> freeTimeRefreshListener = null;
    /** Cached admin rights + banned list from the latest free-time page response. */
    public static boolean freeTimeCanAudit = false;
    public static boolean freeTimeCanBan = false;
    public static final java.util.Set<String> bannedPlayers = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Requests one page of idle songs. Callback runs on the client thread. */
    public static void requestFreeTimePage(int page, int pageSize, String scope,
                                           java.util.function.Consumer<com.google.gson.JsonObject> callback) {
        if (!ConcertoClient.isServerAvailable()) {
            callback.accept(new com.google.gson.JsonObject());
            return;
        }
        String requestId = UUID.randomUUID().toString();
        FREE_TIME_CALLBACKS.put(requestId, callback);
        String payload = page + ":" + pageSize + ":" + (scope == null ? "" : scope);
        ConcertoClient.getBridge().sendPayload(new ConcertoPayload(ConcertoPayload.Channel.FREE_TIME,
                com.tcs.tmusic.core.network.FreeTimePacket.encodeRequest(
                        requestId, com.tcs.tmusic.core.network.FreeTimePacket.PAGE, payload)));
    }

    /** Backward-compatible overload (all groups). */
    public static void requestFreeTimePage(int page, int pageSize,
                                           java.util.function.Consumer<com.google.gson.JsonObject> callback) {
        requestFreeTimePage(page, pageSize, "", callback);
    }

    /** Registers a listener called when the server signals that idle data changed. */
    public static void setFreeTimeRefreshListener(java.util.function.Consumer<com.google.gson.JsonObject> listener) {
        freeTimeRefreshListener = listener;
    }

    private static void freeTimeReceiver(ConcertoPayload payload) {
        String str = payload.string;
        if (com.tcs.tmusic.core.network.FreeTimePacket.REFRESH.equals(str)) {
            java.util.function.Consumer<com.google.gson.JsonObject> listener = freeTimeRefreshListener;
            if (listener != null) Minecraft.getInstance().execute(() -> listener.accept(null));
            return;
        }
        com.tcs.tmusic.core.network.FreeTimePacket.PageResponse response =
                com.tcs.tmusic.core.network.FreeTimePacket.decodePageResponse(str);
        if (response == null) return;
        java.util.function.Consumer<com.google.gson.JsonObject> callback = FREE_TIME_CALLBACKS.remove(response.requestId());
        if (callback == null) return;
        com.google.gson.JsonObject data = response.data();
        // Cache moderation state so the top-bar ban button can check permission.
        if (data != null) {
            freeTimeCanAudit = data.has("canAudit") && data.get("canAudit").getAsBoolean();
            freeTimeCanBan = data.has("canBan") && data.get("canBan").getAsBoolean();
            if (data.has("banned") && data.get("banned").isJsonArray()) {
                bannedPlayers.clear();
                for (com.google.gson.JsonElement be : data.getAsJsonArray("banned")) {
                    if (be.isJsonPrimitive()) bannedPlayers.add(be.getAsString());
                }
            }
        }
        Minecraft.getInstance().execute(() -> callback.accept(data));
    }

    public static void sendC2SMusicData(MusicDataPacket packet) {
        if (!ConcertoClient.isServerAvailable()) {
            LocalPlayer player = Minecraft.getInstance().player;
            JsonObject object = MusicJsonParsers.to(packet.music, false);
            if (player != null && object != null) {
                String code = "Concerto:Share:" +
                        Base64.getEncoder().encodeToString(object.toString().getBytes(StandardCharsets.UTF_8));
                String message = chatFallbackMessage(packet.music, code);
                if (packet.to.equals("@a")) {
                    player.connection.sendChat(message);
                } else {
                    player.connection.sendCommand("msg " + packet.to + " " + message);
                }
            }
            return;
        }
        if (packet.isS2C) {
            throw new RuntimeException("Not an C2S music data packet");
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            throw new RuntimeException("You are NULL, bro :)");
        }
        packet.music.load();
        ConcertoPayload buf = packet.toPacket(player.getName().getString());
        ConcertoClient.getBridge().sendPayload(buf);
    }

    private static String chatFallbackMessage(Music music, String code) {
        String title = sanitizeChatText(music.getMeta().title());
        String link = sanitizeChatText(music.getLink());
        return Component.translatable("tmusic.share.chat_fallback", title, link).getString() + " " + code;
    }

    private static String sanitizeChatText(String text) {
        return text == null ? "" : text.replace('\r', ' ').replace('\n', ' ');
    }

    public static void accept(Player player, UUID uuid, Minecraft client) {
        if (!WAIT_CONFIRMATION.containsKey(uuid)) {
            player.sendSystemMessage(Component.translatable("tmusic.confirm.not_found"));
        } else {
            MusicDataPacket packet = WAIT_CONFIRMATION.get(uuid);
            MinecraftServer server = client.getSingleplayerServer();
            if (server != null) {
                Player from = server.getPlayerList().getPlayerByName(packet.from);
                if (from != null)
                    from.sendSystemMessage(Component.translatable("tmusic.confirm.accept_response", player.getName().getString()));
            }
            MusicPlayer.INSTANCE.playTempMusic(packet.music);
            WAIT_CONFIRMATION.remove(uuid);
            player.sendSystemMessage(Component.translatable("tmusic.confirm.accept"));
        }
    }

    public static void rejectAll(Player player, Minecraft client) {
        MinecraftServer server = client.getSingleplayerServer();
        WAIT_CONFIRMATION.forEach((uuid, packet) -> {
            if (server != null) {
                Player from = server.getPlayerList().getPlayerByName(packet.from);
                if (from != null)
                    from.sendSystemMessage(Component.translatable("tmusic.confirm.reject_response", player.getName().getString()));
            }
        });
        WAIT_CONFIRMATION.clear();
        player.sendSystemMessage(Component.translatable("tmusic.confirm.reject"));
    }

    public static void reject(Player player, UUID uuid, Minecraft client) {
        if (!WAIT_CONFIRMATION.containsKey(uuid)) {
            player.sendSystemMessage(Component.translatable("tmusic.confirm.not_found"));
        } else {
            MusicDataPacket packet = WAIT_CONFIRMATION.get(uuid);
            MinecraftServer server = client.getSingleplayerServer();
            if (server != null) {
                Player from = server.getPlayerList().getPlayerByName(packet.from);
                if (from != null)
                    from.sendSystemMessage(Component.translatable("tmusic.confirm.reject_response", player.getName().getString()));
            }
            WAIT_CONFIRMATION.remove(uuid);
            player.sendSystemMessage(Component.translatable("tmusic.confirm.reject"));
        }
    }

    public static void addToWaitList(Minecraft client, MusicDataPacket packet, Player self) {
        UUID uuid = UUID.randomUUID();
        WAIT_CONFIRMATION.put(uuid, packet);
        if (WAIT_CONFIRMATION.size() > ServerMusicNetworkHandler.WAIT_LIST_MAX_SIZE) {
            removeFirst();
        }
        ConcertoRunner.run(() -> {
            if (ClientConfig.INSTANCE.options.confirmAfterReceived) {
                self.sendSystemMessage(CommandUtil.PAGE_SPLIT);
                self.sendSystemMessage(ShareMusicCommand.chatMessageBuilder(uuid, packet.from, packet.music.getMeta().title()));
                self.sendSystemMessage(CommandUtil.PAGE_SPLIT);
            } else {
                accept(self, uuid, client);
            }
        });
    }

    public static void musicDataReceiver(ConcertoPayload payload) {
        try {
            MusicDataPacket packet = MusicDataPacket.fromPacket(payload, true);
            Player self = Minecraft.getInstance().player;
            if (packet != null && packet.music != null && self != null) {
                addToWaitList(Minecraft.getInstance(), packet, self);
            } else {
                ConcertoClient.LOGGER.warn("Received an unknown music data packet");
            }
        } catch (Exception e) {
            ConcertoClient.LOGGER.warn("Received an unsafe music data packet");
            // Ignore unsafe music
        }
    }

    public static void playerJoinHandshake(ConcertoPayload payload) {
        String str = payload.string;
        LocalPlayer player = Minecraft.getInstance().player;
        if (!str.startsWith(ConcertoPayload.HANDSHAKE_STRING) || player == null) return;
        String[] args = str.split(":");
        if (args.length < 4) {
            player.sendSystemMessage(Component.translatable("tmusic.server_invalid_version"));
            ConcertoClient.LOGGER.warn("Server handshake with an invalid version");
            return;
        }
        String version = args[1];
        if (!version.equals(ConcertoPayload.VERSION)) {
            player.sendSystemMessage(Component.translatable("tmusic.invalid_version", version));
            ConcertoClient.LOGGER.warn("Server/Client handshake with an invalid version");
            return;
        }
        if (args[2].equals("CallJoin")) {
            String playerName = args[3];
            if (playerName.equals(player.getName().getString())) {
                ConcertoClient.serverAvailable = true;
                ConcertoClient.LOGGER.info("Concerto has been installed in this server");
                // Players are auto-joined to the server-wide room by the server;
                // no invite / manual join command needed.
            }
        }
    }

    public static void auditionDataSyncReceiver(ConcertoPayload payload) {
        String str = payload.string;
        String[] args = str.split(";");
        if (args.length != 3) return;
        try {
            if (args[0].equals("DEL")) {
                WAIT_AUDITION.remove(UUID.fromString(args[1]));
            } else if (args[0].equals("ADD")) {
                Music music = MusicJsonParsers.from(JsonUtil.from(args[2]));
                if (music != null) WAIT_AUDITION.put(UUID.fromString(args[1]), music);
            }
        } catch (IllegalArgumentException e) {
            ConcertoClient.LOGGER.error("Received an AuditionSyncDataPacket with illegal UUID: {}", args[1]);
        }
    }

    public static void presetRadiosReceiver(ConcertoPayload payload) {
        ConcertoRunner.run(() -> ConcertoClient.presetRadios = PresetPlaylistsConfig.fromJson(payload.string).stream().filter(playlist ->
                playlist.getList().stream().allMatch(MusicDataPacket::isMusicSafe)).toList(), () -> {
            Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() instanceof PresetRadiosScreen screen) {
                screen.reset();
            }
        });
    }
}
