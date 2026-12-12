package com.tcs.tmusic.core.enums;

import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.SimpleStringIdentifiable;

public enum Sources implements SimpleStringIdentifiable {
    LOCAL_FILE,
    INTERNET,
    NETEASE_CLOUD,
    QQ_MUSIC,
    KUGOU_MUSIC,
    BILIBILI,
    SHARED;

    public String getName() {
        return Concerto.getCoreBridge().getTranslatable(this.getKey("source"));
    }

    public String getKey(String main) {
        return "tmusic." + main + "." + this.asString();
    }

    public static String getI18nString(String source) {
        return Concerto.getCoreBridge().getTranslatable("tmusic.source." + source);
    }
}