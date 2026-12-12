package com.tcs.tmusic.core.network;

import com.google.gson.JsonArray;
import com.tcs.tmusic.core.util.JsonUtil;

import java.util.Objects;

/**
 * Wire format for server-side search. Uses a simple record-id so the client can
 * match an asynchronous reply to the request that produced it.
 *
 * <p>Payload layout (all fields are UTF-8, separated by a single {@code \n}):
 * <pre>
 *   C2S: "Q" \n requestId \n type \n page \n keyword
 *   S2C: "A" \n requestId \n jsonArray
 * </pre>
 * The keyword is last so it may safely contain newlines-free arbitrary text.
 */
public class MusicSearchPacket {

    public static final String SEARCH_RESULT_KEY = "SEARCH_RESULT";

    public static String encodeRequest(String requestId, String type, int page, String keyword) {
        return "Q\n" + requestId + "\n" + type + "\n" + page + "\n" + safe(keyword);
    }

    public static Request decodeRequest(String payload) {
        try {
            String[] parts = payload.split("\n", 5);
            if (parts.length != 5 || !parts[0].equals("Q")) return null;
            return new Request(parts[1], parts[2], Integer.parseInt(parts[3]), parts[4]);
        } catch (Exception e) {
            return null;
        }
    }

    public static String encodeResponse(String requestId, JsonArray result) {
        return "A\n" + requestId + "\n" + (result == null ? new JsonArray() : result);
    }

    public static Response decodeResponse(String payload) {
        try {
            String[] parts = payload.split("\n", 3);
            if (parts.length != 3 || !parts[0].equals("A")) return null;
            JsonArray array = JsonUtil.from(parts[2]).getAsJsonArray();
            return new Response(parts[1], array);
        } catch (Exception e) {
            return null;
        }
    }

    private static String safe(String keyword) {
        return Objects.requireNonNullElse(keyword, "").replace('\n', ' ').replace('\r', ' ');
    }

    public record Request(String requestId, String type, int page, String keyword) {
    }

    public record Response(String requestId, JsonArray result) {
    }
}
