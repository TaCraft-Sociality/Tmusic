package com.tcs.tmusic.core.network;

import com.google.gson.JsonArray;
import com.tcs.tmusic.core.util.JsonUtil;

/** Wire format for free-time playlist management (C2S requests, S2C list replies). */
public class FreeTimePacket {

    public static final String LIST = "LIST";
    /** C2S: request one page of idle-song metadata: payload = "page:pageSize". */
    public static final String PAGE = "PAGE";

    /** S2C refresh hint (no data, just tells clients to re-request their page). */
    public static final String REFRESH = "REFRESH";

    /** C2S: "reqId \n command \n payload". */
    public static String encodeRequest(String requestId, String command, String payload) {
        return requestId + "\n" + command + "\n" + (payload == null ? "" : payload.replace('\n', ' '));
    }

    public static Request decodeRequest(String payload) {
        try {
            String[] parts = payload.split("\n", 3);
            if (parts.length < 2) return null;
            return new Request(parts[0], parts[1], parts.length == 3 ? parts[2] : "");
        } catch (Exception e) {
            return null;
        }
    }

    /** S2C page: "reqId \n {total, tracks:[{name, songs:[...]}]}". */
    public static String encodePageResponse(String requestId, com.google.gson.JsonObject data) {
        return requestId + "\n" + (data == null ? new com.google.gson.JsonObject() : data);
    }

    /** Parses "page:pageSize[:scope]" from a PAGE request payload. */
    public static int[] parsePage(String payload) {
        try {
            String[] parts = payload.split(":");
            return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (Exception e) {
            return new int[]{0, 20};
        }
    }

    /** Optional third segment of a PAGE payload: "shared" | "other" | group id. */
    public static String parseScope(String payload) {
        try {
            String[] parts = payload.split(":", 3);
            return parts.length == 3 ? parts[2] : "";
        } catch (Exception e) {
            return "";
        }
    }

    public static PageResponse decodePageResponse(String payload) {
        try {
            String[] parts = payload.split("\n", 2);
            if (parts.length != 2) return null;
            com.google.gson.JsonObject obj = JsonUtil.from(parts[1]).getAsJsonObject();
            return new PageResponse(parts[0], obj);
        } catch (Exception e) {
            return null;
        }
    }

    public record Request(String requestId, String command, String payload) {
    }

    public record PageResponse(String requestId, com.google.gson.JsonObject data) {
    }
}
