package com.tcs.tmusic.core.http.netease;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.tcs.tmusic.core.music.NeteaseCloudMusic;
import com.tcs.tmusic.core.music.list.NeteaseCloudPlaylist;

import java.util.ArrayList;
import java.util.List;

public class NeteaseCloudUser {

    public long uid;
    public String nickname;
    public String signature;
    public String avatarUrl;
    public boolean loggedIn = false;
    /** Netease membership: vipType 0 = regular; >0 = VIP (11 = 黑胶VIP). */
    public int vipType = 0;
    public int vipLevel = 0;

    public final NeteaseCloudApiClient apiClient;

    public NeteaseCloudUser(NeteaseCloudApiClient apiClient) {
        this.apiClient = apiClient;
    }

    public boolean updateLoginStatus() {
        JsonObject object = this.apiClient.getBackend().getUserAccount();
        if (object == null || !object.has("account") || object.get("account").isJsonNull()
                || !object.has("profile") || object.get("profile").isJsonNull()) {
            this.loggedIn = false;
        } else {
            JsonObject account = object.getAsJsonObject("account");
            JsonObject accountProfile = object.getAsJsonObject("profile");
            this.uid = accountProfile.get("userId").getAsLong();
            if (account != null && account.has("vipType") && account.get("vipType").isJsonPrimitive()) {
                try { this.vipType = account.get("vipType").getAsInt(); } catch (Exception ignored) {}
            }
            if (accountProfile.has("vipLevel") && accountProfile.get("vipLevel").isJsonPrimitive()) {
                try { this.vipLevel = accountProfile.get("vipLevel").getAsInt(); } catch (Exception ignored) {}
            }
            JsonObject detail = this.apiClient.getBackend().getUserDetail(this.uid);
            if (detail == null || !detail.has("profile") || detail.get("profile").isJsonNull()) return false;
            JsonObject profile = detail.getAsJsonObject("profile");
            this.nickname = profile.get("nickname").getAsString();
            this.signature = profile.get("signature").getAsString();
            this.avatarUrl = profile.get("defaultAvatar").getAsBoolean() ? "" : profile.get("avatarUrl").getAsString();
            return this.loggedIn = true;
        }
        return false;
    }

    /** Human-readable login/VIP status for the admin diagnostic command. */
    public String describeStatus() {
        if (!this.loggedIn) return "Not logged in (no valid Netease cookie)";
        String vip = this.vipType > 0
                ? ("VIP (vipType=" + this.vipType + ", level=" + this.vipLevel + ")")
                : "Not VIP (free account — some songs are trial-only)";
        return "Logged in as " + this.nickname + " (uid=" + this.uid + ") — " + vip;
    }

    public void logout() {
        this.apiClient.getBackend().logout();
        this.apiClient.clearCookie();
        this.loggedIn = false;
    }

    public List<NeteaseCloudPlaylist> getUserPlaylists(int page) {
        List<NeteaseCloudPlaylist> lists = new ArrayList<>();
        JsonObject object = this.apiClient.getBackend().getUserPlaylists(this.uid, page);
        if (object != null && object.has("playlist") && object.get("playlist").isJsonArray()) {
            JsonArray array = object.getAsJsonArray("playlist");
            array.forEach(element -> lists.add(new NeteaseCloudPlaylist(element.getAsJsonObject(), false, true)));
        }
        return lists;
    }

    public boolean likeMusic(String id, boolean like) {
        JsonObject object = this.apiClient.getBackend().likeMusic(id, like);
        return object != null && object.get("code").getAsInt() == 200;
    }

    public boolean likeMusic(NeteaseCloudMusic music) {
        return this.likeMusic(music.getId(), true);
    }

    public boolean dislikeMusic(NeteaseCloudMusic music) {
        return this.likeMusic(music.getId(), false);
    }

}
