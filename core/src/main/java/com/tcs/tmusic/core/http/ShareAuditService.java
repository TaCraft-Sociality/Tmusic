package com.tcs.tmusic.core.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Server-side queue of player-submitted tracks awaiting moderator approval,
 * plus the persistent shared playlist. Approved tracks are appended to a
 * dedicated non-removable group (id = "shared") in freeTimeGroups.
 */
public final class ShareAuditService {

    /** Fixed id of the server-wide shared playlist group. */
    public static final String SHARED_GROUP_ID = "shared";
    public static final String SHARED_GROUP_NAME = "全服共享歌单";

    /** A pending submission with a stable id so approvals never hit the wrong entry. */
    public record Pending(String id, String submitter, Music music) {
    }

    private static final List<Pending> PENDING = new CopyOnWriteArrayList<>();

    private static File queueFile() {
        return new File("Tmusic", "pending_audit.json");
    }

    /** Loads the pending queue from disk (called on server startup). */
    public static void load() {
        File f = queueFile();
        if (!f.exists()) return;
        try (FileReader reader = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) return;
            PENDING.clear();
            for (JsonElement e : root.getAsJsonArray()) {
                if (!e.isJsonObject()) continue;
                JsonObject obj = e.getAsJsonObject();
                String id = obj.has("id") ? obj.get("id").getAsString() : UUID.randomUUID().toString();
                String submitter = obj.has("submitter") ? obj.get("submitter").getAsString() : "?";
                Music music = obj.has("music") ? MusicJsonParsers.from(obj.getAsJsonObject("music"), true) : null;
                if (music != null) PENDING.add(new Pending(id, submitter, music));
            }
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to load pending audit queue", ex);
        }
    }

    private static void persist() {
        try {
            JsonArray arr = new JsonArray();
            for (Pending p : PENDING) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", p.id());
                obj.addProperty("submitter", p.submitter());
                JsonObject musicObj = MusicJsonParsers.to(p.music());
                if (musicObj != null) obj.add("music", musicObj);
                arr.add(obj);
            }
            File f = queueFile();
            if (!f.getParentFile().exists()) f.getParentFile().mkdirs();
            try (FileWriter writer = new FileWriter(f, false)) {
                writer.write(arr.toString());
            }
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to persist pending audit queue", ex);
        }
    }

    /** Submits a track to the review queue. Skips duplicates already pending. */
    public static boolean submit(String submitter, Music music) {
        if (music == null) return false;
        String key = trackKey(music);
        // Don't queue the same track twice while it's still pending.
        for (Pending p : PENDING) {
            if (trackKey(p.music()).equals(key)) return false;
        }
        if (PENDING.size() >= 200) PENDING.remove(0);
        PENDING.add(new Pending(UUID.randomUUID().toString(), submitter, music));
        persist();
        return true;
    }

    public static List<Pending> pending() {
        return new ArrayList<>(PENDING);
    }

    /** Approves a pending entry by its stable id, appending it if not already shared. */
    public static boolean approve(String id) {
        Pending target = null;
        for (Pending p : PENDING) {
            if (p.id().equals(id)) { target = p; break; }
        }
        if (target == null) return false;
        PENDING.remove(target);
        appendToShared(target.music());
        persist();
        return true;
    }

    public static boolean reject(String id) {
        Pending target = null;
        for (Pending p : PENDING) {
            if (p.id().equals(id)) { target = p; break; }
        }
        if (target == null) return false;
        PENDING.remove(target);
        persist();
        return true;
    }

    /** Clears the shared group's tracks (group itself remains). */
    public static void clearShared() {
        if (ServerMusicAgent.INSTANCE == null) return;
        FreeTimeGroup shared = sharedGroup();
        if (shared != null) {
            shared.getTracks().clear();
            ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
            FreeTimeMusicService.persistAll();
        }
    }

    /** Removes one track from the shared group by index. */
    public static boolean removeShared(int index) {
        if (ServerMusicAgent.INSTANCE == null) return false;
        FreeTimeGroup shared = sharedGroup();
        if (shared == null || index < 0 || index >= shared.getTracks().size()) return false;
        shared.getTracks().remove(index);
        ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
        FreeTimeMusicService.persistAll();
        return true;
    }

    /** Identity key for a track, based on its metadata (title | author | source). */
    public static String trackKey(Music music) {
        if (music == null) return "";
        com.tcs.tmusic.core.music.meta.music.MusicMetaData meta = music.getMeta();
        if (meta == null) return "";
        String title = meta.title() != null ? meta.title() : "";
        String author = meta.author() != null ? meta.author() : "";
        String src = meta.getSource() != null ? meta.getSource() : "";
        return src + "|" + title + "|" + author;
    }

    private static void appendToShared(Music music) {
        if (ServerMusicAgent.INSTANCE == null) return;
        FreeTimeGroup shared = sharedGroup();
        if (shared == null) {
            shared = new FreeTimeGroup(SHARED_GROUP_ID, SHARED_GROUP_NAME);
            shared.setSourceFileName("music_agent_shared.json");
            ServerMusicAgent.INSTANCE.freeTimeGroups.add(0, shared);
        }
        // De-duplicate: never add the same track twice.
        String key = trackKey(music);
        for (Music existing : shared.getTracks()) {
            if (trackKey(existing).equals(key)) return;
        }
        shared.getTracks().add(music);
        ServerMusicAgent.INSTANCE.rebuildFreeTimePlaylist();
        FreeTimeMusicService.persistAll();
    }

    /** Returns the shared group, if it exists. */
    public static FreeTimeGroup sharedGroup() {
        if (ServerMusicAgent.INSTANCE == null) return null;
        for (FreeTimeGroup g : ServerMusicAgent.INSTANCE.freeTimeGroups) {
            if (SHARED_GROUP_ID.equals(g.getId())) return g;
        }
        return null;
    }

    /** Serializes the pending queue for S2C sync (id included). */
    public static JsonArray pendingToJson() {
        JsonArray arr = new JsonArray();
        for (Pending p : PENDING) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", p.id());
            obj.addProperty("submitter", p.submitter());
            JsonObject musicObj = MusicJsonParsers.to(p.music());
            if (musicObj != null) obj.add("music", musicObj);
            arr.add(obj);
        }
        return arr;
    }
}
