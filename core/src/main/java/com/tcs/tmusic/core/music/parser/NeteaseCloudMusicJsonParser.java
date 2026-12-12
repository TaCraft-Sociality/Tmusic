package com.tcs.tmusic.core.music.parser;

import com.google.gson.JsonObject;
import com.tcs.tmusic.core.api.JsonParser;
import com.tcs.tmusic.core.enums.Sources;
import com.tcs.tmusic.core.music.NeteaseCloudMusic;

public class NeteaseCloudMusicJsonParser implements JsonParser<NeteaseCloudMusic> {
    @Override
    public NeteaseCloudMusic fromJson(JsonObject object) {
        return new NeteaseCloudMusic(object.get("id").getAsString(),
                NeteaseCloudMusic.Level.valueOf(object.get("level").getAsString()));
    }

    @Override
    public JsonObject toJson(JsonObject object, NeteaseCloudMusic music) {
        object.addProperty("id", music.getId());
        object.addProperty("level", music.getLevel().toString());
        return object;
    }

    @Override
    public String name() {
        return Sources.NETEASE_CLOUD.asString();
    }
}
