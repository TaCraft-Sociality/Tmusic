package com.tcs.tmusic.core.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.tcs.tmusic.core.Concerto;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** Persistent list of players banned from requesting songs / voting to skip. */
public final class BanService {

    private static final Set<String> BANNED = new CopyOnWriteArraySet<>();

    private static File file() {
        return new File("Tmusic", "banned_players.json");
    }

    public static void load() {
        File f = file();
        if (!f.exists()) return;
        try (FileReader reader = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) return;
            BANNED.clear();
            for (JsonElement e : root.getAsJsonArray()) BANNED.add(e.getAsString());
            Concerto.getLogger().info("[Ban] loaded {} banned player(s)", BANNED.size());
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to load banned players", ex);
        }
    }

    private static void persist() {
        try {
            JsonArray arr = new JsonArray();
            for (String s : new ArrayList<>(BANNED)) arr.add(s);
            File f = file();
            if (!f.getParentFile().exists()) f.getParentFile().mkdirs();
            try (FileWriter writer = new FileWriter(f, false)) {
                writer.write(arr.toString());
            }
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to persist banned players", ex);
        }
    }

    public static boolean isBanned(String player) {
        return player != null && BANNED.contains(player);
    }

    public static boolean ban(String player) {
        if (player == null || player.isEmpty()) return false;
        boolean added = BANNED.add(player);
        if (added) persist();
        return added;
    }

    public static boolean unban(String player) {
        if (player == null) return false;
        boolean removed = BANNED.remove(player);
        if (removed) persist();
        return removed;
    }

    public static List<String> list() {
        Set<String> sorted = new LinkedHashSet<>(BANNED);
        List<String> out = new ArrayList<>(sorted);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static JsonArray listToJson() {
        JsonArray arr = new JsonArray();
        for (String s : list()) arr.add(s);
        return arr;
    }
}
