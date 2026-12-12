package com.tcs.tmusic.core.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tcs.tmusic.core.Concerto;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Server-side language lookup. Unlike a translation key sent to the client,
 * this resolves the key into a concrete string on the server, so vanilla
 * clients (which lack the mod's language files) can still read chat messages.
 */
public final class ServerLang {

    private static JsonObject LANG = new JsonObject();

    static {
        reload();
    }

    /** Loads zh_cn.json bundled in the core resources. */
    public static void reload() {
        try (InputStream in = ServerLang.class.getClassLoader()
                .getResourceAsStream("assets/tmusic/lang/zh_cn.json")) {
            if (in == null) return;
            JsonElement parsed = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            if (parsed.isJsonObject()) LANG = parsed.getAsJsonObject();
        } catch (Exception e) {
            Concerto.getLogger().warn("Failed to load server language file", e);
        }
    }

    /** Returns the formatted plain-text value for a key, or the key itself if unknown. */
    public static String translate(String key, Object... args) {
        JsonElement e = LANG.get(key);
        if (e == null || !e.isJsonPrimitive()) return key;
        String pattern = e.getAsString();
        Object[] formatted = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            // Keep numbers as-is: String.format("%d", ...) needs an integral
            // argument; coercing everything to String breaks %d placeholders.
            formatted[i] = a == null ? "" : a;
        }
        try {
            return String.format(pattern, formatted);
        } catch (Exception ex) {
            return pattern;
        }
    }
}
