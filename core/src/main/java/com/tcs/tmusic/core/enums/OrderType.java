package com.tcs.tmusic.core.enums;

import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.SimpleStringIdentifiable;

public enum OrderType implements SimpleStringIdentifiable {
    NORMAL,
    RANDOM,
    REVERSED,
    LOOP;

    public String getName() {
        return Concerto.getCoreBridge().getTranslatable("tmusic.order." + this.asString());
    }
}
