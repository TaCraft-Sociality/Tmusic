package com.tcs.tmusic.core.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.config.ClientConfig;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.NeteaseCloudMusic;
import com.tcs.tmusic.core.music.meta.music.list.PlaylistMetaData;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.Pair;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server-side helper for importing and managing Netease Cloud links as
 * individually removable idle-playlist groups. Each group is persisted to its
 * own file under Tmusic/preset_radios and picked up on server load.
 */
public final class FreeTimeMusicService {

    private FreeTimeMusicService() {
    }

    public enum LinkType {
        SONG, PLAYLIST, ALBUM
    }

    public record ParsedLink(LinkType type, String id) {
    }

    private static final Pattern QUERY_ID = Pattern.compile("[?&]id=(\\d+)");
    private static final Pattern PATH_ID = Pattern.compile("/(song|playlist|album|album_song)/(\\d+)");

    /** Parses a Netease Cloud URL, a short link, or a bare numeric id. */
    public static ParsedLink parseLink(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        if (s.matches("\\d+")) return new ParsedLink(LinkType.SONG, s);

        Matcher q = QUERY_ID.matcher(s);
        if (q.find()) {
            String id = q.group(1);
            String lower = s.toLowerCase();
            if (lower.contains("/playlist") || lower.contains("playlist?")) {
                return new ParsedLink(LinkType.PLAYLIST, id);
            }
            if (lower.contains("/album") || lower.contains("album?")) {
                return new ParsedLink(LinkType.ALBUM, id);
            }
            return new ParsedLink(LinkType.SONG, id);
        }

        Matcher p = PATH_ID.matcher(s);
        if (p.find()) {
            String kind = p.group(1).toLowerCase();
            String id = p.group(2);
            LinkType type = kind.contains("playlist") ? LinkType.PLAYLIST
                    : (kind.contains("album") ? LinkType.ALBUM : LinkType.SONG);
            return new ParsedLink(type, id);
        }
        return null;
    }

    private record Fetched(String name, List<Music> musics) {}

    /** Fetches tracks + title from a Netease link (shared by import and update). */
    private static Fetched fetchLink(String raw) {
        ParsedLink link = parseLink(raw);
        if (link == null) return null;
        List<Music> musics = new ArrayList<>();
        String name = raw;
        try {
            NeteaseCloudApiClient api = NeteaseCloudApiClient.INSTANCE;
            NeteaseCloudMusic.Level level = ClientConfig.INSTANCE.options.neteaseMusicQuality;
            switch (link.type()) {
                case PLAYLIST -> {
                    Pair<ArrayList<Music>, PlaylistMetaData> result = api.getPlaylist(link.id(), level);
                    if (result != null && result.getFirst() != null) musics.addAll(result.getFirst());
                    if (result != null && result.getSecond() != null) name = result.getSecond().title();
                }
                case ALBUM -> {
                    Pair<ArrayList<Music>, PlaylistMetaData> result = api.getAlbum(link.id(), level);
                    if (result != null && result.getFirst() != null) musics.addAll(result.getFirst());
                    if (result != null && result.getSecond() != null) name = result.getSecond().title();
                }
                case SONG -> {
                    JsonObject detail = api.getMusicDetail(link.id());
                    Music song = parseSongDetail(detail, level);
                    if (song != null) {
                        musics.add(song);
                        if (song.getMeta() != null) name = song.getMeta().title();
                    }
                }
            }
        } catch (Exception e) {
            Concerto.getLogger().warn("Failed to fetch Netease link '{}': {}", raw, e.getMessage());
        }
        return new Fetched(name, musics);
    }

    /**
     * Imports a Netease link as a NEW group.
     *
     * @return the number of imported tracks, or -1 if the link could not be parsed.
     */
    public static int importLink(String raw) {
        Fetched fetched = fetchLink(raw);
        if (fetched == null) return -1;
        List<Music> musics = fetched.musics();
        if (!musics.isEmpty() && ServerMusicAgent.INSTANCE != null) {
            FreeTimeGroup group = FreeTimeGroup.create(fetched.name());
            group.setSourceUrl(raw);
            group.addAll(musics);
            ServerMusicAgent.INSTANCE.freeTimeGroups.add(group);
            ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
            persistGroup(group);
        }
        return musics.size();
    }

    /**
     * Re-fetches a Netease-backed group from its stored source URL, replacing
     * its tracks. Returns the new track count, or -1 if the group has no source
     * link / could not be found / fetch failed.
     */
    public static int updateGroup(String idOrPrefix) {
        if (ServerMusicAgent.INSTANCE == null || idOrPrefix == null) return -1;
        FreeTimeGroup target = null;
        for (FreeTimeGroup g : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            if (g.getId().equals(idOrPrefix) || g.getId().startsWith(idOrPrefix)) { target = g; break; }
        }
        if (target == null || target.getSourceUrl() == null) return -1;
        Fetched fetched = fetchLink(target.getSourceUrl());
        if (fetched == null || fetched.musics().isEmpty()) return -1;
        target.setName(fetched.name());
        target.getTracks().clear();
        target.getTracks().addAll(fetched.musics());
        ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
        persistGroup(target);
        broadcastRefresh();
        return fetched.musics().size();
    }

    private static void broadcastRefresh() {
        com.tcs.tmusic.core.room.agent.ServerMusicNetworkAudit.notifyAuditListeners();
    }

    private static final java.util.concurrent.ScheduledExecutorService REFRESH_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "Concerto-FreeTime-Refresh");
                t.setDaemon(true);
                return t;
            });

    /** Starts the periodic refresh of Netease-backed groups. Call once on server init. */
    public static void startAutoRefresh() {
        int hours = ServerConfig.INSTANCE.options.freeTimeRefreshHours;
        if (hours <= 0) return;
        try {
            REFRESH_EXECUTOR.scheduleAtFixedRate(() -> {
                try {
                    if (ServerMusicAgent.INSTANCE == null) return;
                    java.util.List<String> ids = new java.util.ArrayList<>();
                    for (FreeTimeGroup g : ServerMusicAgent.INSTANCE.freeTimeGroups) {
                        if (g.getSourceUrl() != null && !com.tcs.tmusic.core.http.ShareAuditService.SHARED_GROUP_ID.equals(g.getId())) {
                            ids.add(g.getId());
                        }
                    }
                    for (String id : ids) {
                        int n = updateGroup(id);
                        Concerto.getLogger().info("[FreeTime] auto-refreshed group {} ({} tracks)", id, n);
                    }
                } catch (Exception ex) {
                    Concerto.getLogger().warn("FreeTime auto-refresh error", ex);
                }
            }, hours, hours, java.util.concurrent.TimeUnit.HOURS);
            Concerto.getLogger().info("[FreeTime] auto-refresh every {} hour(s)", hours);
        } catch (Exception e) {
            Concerto.getLogger().warn("Failed to start FreeTime auto-refresh", e);
        }
    }

    /** Removes a group by id (accepts a full id or an 8-char prefix). */
    public static boolean removeGroup(String idOrPrefix) {
        if (ServerMusicAgent.INSTANCE == null || idOrPrefix == null) return false;
        // The server-wide shared group cannot be deleted, only cleared.
        if (ShareAuditService.SHARED_GROUP_ID.equals(idOrPrefix)
                || ShareAuditService.SHARED_GROUP_ID.startsWith(idOrPrefix)) return false;
        FreeTimeGroup target = null;
        for (FreeTimeGroup group : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            if (group.getId().equals(idOrPrefix)
                    || group.getId().startsWith(idOrPrefix)) { target = group; break; }
        }
        if (target == null) return false;
        if (ShareAuditService.SHARED_GROUP_ID.equals(target.getId())) return false;
        ServerMusicAgent.INSTANCE.freeTimeGroups.remove(target);
        ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
        // Delete by the exact source filename first: legacy files ("music_agent.json")
        // don't follow the "music_agent_<id>.json" convention, so building the name
        // from the id fails to remove them and the group resurrects on restart.
        String source = target.getSourceFileName();
        File file = source != null
                ? new File(groupFolder(), source)
                : new File(groupFolder(), "music_agent_" + target.getId() + ".json");
        if (file.exists()) file.delete();
        return true;
    }

    /** Clears all groups. */
    public static void clearAll() {
        if (ServerMusicAgent.INSTANCE == null) return;
        // `freetime clear` removes all IMPORTED groups but leaves the shared
        // playlist completely untouched (group + contents). Use `freetime
        // clearshared` to empty the shared playlist's contents.
        FreeTimeGroup shared = ShareAuditService.sharedGroup();
        ServerMusicAgent.INSTANCE.freeTimeGroups.clear();
        if (shared != null) ServerMusicAgent.INSTANCE.freeTimeGroups.add(shared);
        ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
        File folder = groupFolder();
        File[] files = folder.listFiles((dir, name) ->
                name.toLowerCase().startsWith("music_agent_") && name.endsWith(".json")
                        && !name.equalsIgnoreCase("music_agent_shared.json"));
        if (files != null) for (File file : files) file.delete();
    }

    private static File groupFolder() {
        File folder = new File("Tmusic/preset_radios");
        if (!folder.exists()) folder.mkdirs();
        return folder;
    }

    /** Persists a single group to its own JSON file. */
    private static void persistGroup(FreeTimeGroup group) {
        try {
            File folder = groupFolder();
            com.google.gson.JsonObject playlist = new com.google.gson.JsonObject();
            playlist.addProperty("title", group.getName());
            playlist.addProperty("author", "Concerto");
            playlist.addProperty("createTime", "");
            playlist.addProperty("description", "Auto-persisted idle playlist group");
            playlist.addProperty("isAlbum", false);
            if (group.getSourceUrl() != null) playlist.addProperty("sourceUrl", group.getSourceUrl());
            playlist.add("list", songsToJson(group.getTracks()));
            try (FileWriter writer = new FileWriter(new File(folder, "music_agent_" + group.getId() + ".json"), false)) {
                writer.write(playlist.toString());
            }
        } catch (Exception e) {
            Concerto.getLogger().warn("Failed to persist free-time group: {}", e.getMessage());
        }
    }

    /** Persists all groups. */
    public static void persistAll() {
        if (ServerMusicAgent.INSTANCE == null) return;
        for (FreeTimeGroup group : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            persistGroup(group);
        }
    }

    private static Music parseSongDetail(JsonObject detail, NeteaseCloudMusic.Level level) {
        if (detail == null) return null;
        try {
            JsonArray songs = detail.getAsJsonArray("songs");
            JsonElement first = (songs != null && songs.size() > 0) ? songs.get(0) : detail;
            JsonObject obj = first.getAsJsonObject();
            if (!obj.has("id")) return null;
            return new NeteaseCloudMusic(obj, level);
        } catch (Exception e) {
            return null;
        }
    }

    private static JsonArray songsToJson(List<Music> musics) {
        JsonArray array = new JsonArray();
        for (Music music : musics) {
            JsonObject json = MusicJsonParsers.to(music, true);
            if (json != null) array.add(json);
        }
        return array;
    }

    /**
     * Serializes ALL groups for pushing to clients: an array of
     * {id, name, tracks:[...]} objects.
     */
    public static JsonArray listToJson() {
        JsonArray array = new JsonArray();
        if (ServerMusicAgent.INSTANCE == null) return array;
        for (FreeTimeGroup group : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", group.getId());
            obj.addProperty("name", group.getName());
            obj.add("tracks", songsToJson(group.getTracks()));
            array.add(obj);
        }
        return array;
    }

    /**
     * Builds one page of song metadata for a client request.
     * scope selects which groups are paged:
     *   "shared"          -> only the server-wide shared group
     *   "other"           -> all imported (non-shared) groups flattened
     *   "<group id>"      -> one specific group
     * Empty/legacy scope pages all groups (backward compatible).
     * Returns {total, groups:[{name, tracks}], groupsMeta:[{id,name,count}], pending}.
     */
    public static JsonObject buildPage(int page, int pageSize, String scope) {
        JsonObject result = new JsonObject();
        JsonArray groupsJson = new JsonArray();
        JsonArray groupsMeta = new JsonArray();
        if (page < 0) page = 0;
        if (pageSize < 1) pageSize = 20;
        if (scope == null) scope = "";
        final String finalScope = scope;

        java.util.List<FreeTimeGroup> all = ServerMusicAgent.INSTANCE == null
                ? java.util.Collections.emptyList()
                : ServerMusicAgent.INSTANCE.freeTimeGroups;

        // Lightweight metadata of every group (for the "other groups" browser).
        for (FreeTimeGroup g : all) {
            JsonObject meta = new JsonObject();
            meta.addProperty("id", g.getId());
            meta.addProperty("name", g.getName());
            meta.addProperty("count", g.size());
            meta.addProperty("shared", ShareAuditService.SHARED_GROUP_ID.equals(g.getId()));
            groupsMeta.add(meta);
        }

        // Filter groups by scope.
        java.util.List<FreeTimeGroup> target = new java.util.ArrayList<>();
        for (FreeTimeGroup g : all) {
            boolean isShared = ShareAuditService.SHARED_GROUP_ID.equals(g.getId());
            boolean include;
            if ("shared".equals(finalScope)) {
                include = isShared;
            } else if ("other".equals(finalScope)) {
                include = !isShared;
            } else if (!finalScope.isEmpty()) {
                include = g.getId().equals(finalScope) || g.getId().startsWith(finalScope);
            } else {
                include = true; // legacy: all groups
            }
            if (include) target.add(g);
        }

        int total = 0;
        for (FreeTimeGroup g : target) total += g.size();
        int start = page * pageSize;
        int end = Math.min(start + pageSize, total);

        int cursor = 0;
        for (FreeTimeGroup group : target) {
            if (cursor >= end) break;
            java.util.List<Music> slice = new ArrayList<>();
            for (Music m : group.getTracks()) {
                if (cursor >= start && cursor < end) slice.add(m);
                cursor++;
                if (cursor >= end) break;
            }
            if (!slice.isEmpty()) {
                JsonObject gj = new JsonObject();
                gj.addProperty("name", group.getName());
                gj.add("tracks", songsToJson(slice));
                groupsJson.add(gj);
            }
        }
        result.addProperty("total", total);
        result.add("groups", groupsJson);
        result.add("groupsMeta", groupsMeta);
        result.add("pending", ShareAuditService.pendingToJson());
        result.add("banned", BanService.listToJson());
        // Per-action moderation rights are filled by each platform handler,
        // which has access to the player object (needed for OP / UUID checks).
        return result;
    }

    /** Backward-compatible overload (all groups). */
    public static JsonObject buildPage(int page, int pageSize) {
        return buildPage(page, pageSize, "");
    }

    /** Human-readable group list for the admin `list` command. */
    public static String describeGroups() {
        if (ServerMusicAgent.INSTANCE == null || ServerMusicAgent.INSTANCE.freeTimeGroups.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (FreeTimeGroup group : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            if (i++ > 0) sb.append("\n");
            sb.append("[").append(group.getId().substring(0, Math.min(8, group.getId().length())))
                    .append("] ").append(group.getName()).append(" (").append(group.size()).append(")");
        }
        return sb.toString();
    }
}
