package com.tcs.tmusic.core.music.meta.music;

import com.tcs.tmusic.core.Concerto;

public class UnknownMusicMeta extends TimelessMusicMetaData {

    public UnknownMusicMeta(String source) {
        super(
                Concerto.getCoreBridge().getTranslatable("tmusic.unknown"),
                Concerto.getCoreBridge().getTranslatable("tmusic.unknown"),
                source
        );
    }
}
