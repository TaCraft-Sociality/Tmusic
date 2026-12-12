package com.tcs.tmusic.core.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tcs.tmusic.core.Concerto;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Persistent permission whitelist keyed by player UUID.
 * Three grant types: ban (ban management), verify (song audit), all (both).
 */
public final class PermService {

    public enum Type { BAN, VERIFY, ALL }

    private static final Set<String> BAN = new CopyOnWriteArraySet<>();
    private static final Set<String> VERIFY = new CopyOnWriteArraySet<>();
    private static final Set<String> ALL = new CopyOnWriteArraySet<>();

    /** Optional name cache for display (uuid -> last known name). */
    private static final java.util.Map<String, String> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    private static File file() {
        return new File("Tmusic", "mod_permissions.json");
    }

    public static void load() {
        File f = file();
        if (!f.exists()) return;
        try (FileReader reader = new FileReader(f, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) return;
            JsonObject obj = root.getAsJsonObject();
            BAN.clear(); VERIFY.clear(); ALL.clear(); NAMES.clear();
            readSet(obj, "ban", BAN);
            readSet(obj, "verify", VERIFY);
            readSet(obj, "all", ALL);
            if (obj.has("names") && obj.get("names").isJsonObject()) {
                for (java.util.Map.Entry<String, JsonElement> e : obj.getAsJsonObject("names").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) NAMES.put(e.getKey(), e.getValue().getAsString());
                }
            }
            Concerto.getLogger().info("[Perm] loaded whitelist: {} ban, {} verify, {} all",
                    BAN.size(), VERIFY.size(), ALL.size());
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to load permission whitelist", ex);
        }
    }

    private static void readSet(JsonObject obj, String key, Set<String> target) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return;
        for (JsonElement e : obj.getAsJsonArray(key)) {
            if (e.isJsonPrimitive()) target.add(e.getAsString().toLowerCase(Locale.ROOT));
        }
    }

    private static void persist() {
        try {
            JsonObject obj = new JsonObject();
            obj.add("ban", toArray(BAN));
            obj.add("verify", toArray(VERIFY));
            obj.add("all", toArray(ALL));
            JsonObject names = new JsonObject();
            for (java.util.Map.Entry<String, String> e : NAMES.entrySet()) names.addProperty(e.getKey(), e.getValue());
            obj.add("names", names);
            File f = file();
            if (!f.getParentFile().exists()) f.getParentFile().mkdirs();
            try (FileWriter writer = new FileWriter(f, false)) {
                writer.write(new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj));
            }
        } catch (Exception ex) {
            Concerto.getLogger().warn("Failed to persist permission whitelist", ex);
        }
    }

    private static JsonArray toArray(Set<String> set) {
        JsonArray arr = new JsonArray();
        for (String s : new ArrayList<>(set)) arr.add(s);
        return arr;
    }

    /** Grants a permission type to a UUID. Returns true if newly added. */
    public static boolean grant(Type type, UUID uuid, String name) {
        if (uuid == null) return false;
        String key = uuid.toString().toLowerCase(Locale.ROOT);
        Set<String> target = setOf(type);
        boolean added = target.add(key);
        if (name != null && !name.isEmpty()) NAMES.put(key, name);
        if (added) persist();
        return added;
    }

    /** Revokes a permission type from a UUID. */
    public static boolean revoke(Type type, UUID uuid) {
        if (uuid == null) return false;
        String key = uuid.toString().toLowerCase(Locale.ROOT);
        boolean removed = setOf(type).remove(key);
        // If the player no longer holds any permission, drop the cached name too.
        if (!BAN.contains(key) && !VERIFY.contains(key) && !ALL.contains(key)) NAMES.remove(key);
        if (removed) persist();
        return removed;
    }

    private static Set<String> setOf(Type type) {
        return switch (type) {
            case BAN -> BAN;
            case VERIFY -> VERIFY;
            case ALL -> ALL;
        };
    }

    /** Whether a UUID has ban permission (direct or all). */
    public static boolean hasBan(UUID uuid) {
        if (uuid == null) return false;
        String k = uuid.toString().toLowerCase(Locale.ROOT);
        return BAN.contains(k) || ALL.contains(k);
    }

    /** Whether a UUID has verify (audit) permission (direct or all). */
    public static boolean hasVerify(UUID uuid) {
        if (uuid == null) return false;
        String k = uuid.toString().toLowerCase(Locale.ROOT);
        return VERIFY.contains(k) || ALL.contains(k);
    }

    public static Type parseType(String s) {
        if (s == null) return null;
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "permban", "ban" -> Type.BAN;
            case "permverify", "verify", "audit" -> Type.VERIFY;
            case "permall", "all" -> Type.ALL;
            default -> null;
        };
    }

    /** All known player names for tab completion. */
    public static java.util.Collection<String> names() {
        return new ArrayList<>(NAMES.values());
    }

    /** Human-readable whitelist summary. */
    public static String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("ban: ").append(format(BAN)).append("\nverify: ").append(format(VERIFY))
                .append("\nall: ").append(format(ALL));
        return sb.toString();
    }

    private static String format(Set<String> set) {
        if (set.isEmpty()) return "(empty)";
        List<String> out = new ArrayList<>();
        for (String uuid : set) {
            String name = NAMES.get(uuid);
            out.add(name == null ? uuid : name + "(" + uuid.substring(0, Math.min(8, uuid.length())) + ")");
        }
        return String.join(", ", out);
    }
}
