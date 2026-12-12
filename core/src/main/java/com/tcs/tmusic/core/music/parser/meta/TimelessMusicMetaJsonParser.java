package com.tcs.tmusic.core.music.parser.meta;

import com.google.gson.JsonObject;
import com.tcs.tmusic.core.api.JsonParser;
import com.tcs.tmusic.core.music.meta.music.TimelessMusicMetaData;

public class TimelessMusicMetaJsonParser implements JsonParser<TimelessMusicMetaData> {

    @Override
    public TimelessMusicMetaData fromJson(JsonObject object) {
        TimelessMusicMetaData meta = new TimelessMusicMetaData(
                object.get("author").getAsString(),
                object.get("title").getAsString(),
                object.get("src").getAsString(),
                object.get("pic").getAsString()
        );
        if (object.has("req")) meta.setRequester(object.get("req").getAsString());
        return meta;
    }

    @Override
    public JsonObject toJson(JsonObject object, TimelessMusicMetaData meta) {
        object.addProperty("title", meta.title());
        object.addProperty("src", meta.getSource());
        object.addProperty("author", meta.author());
        object.addProperty("pic", meta.headPictureUrl());
        if (meta.getRequester() != null && !meta.getRequester().isEmpty()) {
            object.addProperty("req", meta.getRequester());
        }
        return object;
    }

    @Override
    public String name() {
        return "timeless";
    }

}
