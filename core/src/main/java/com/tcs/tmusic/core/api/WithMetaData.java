package com.tcs.tmusic.core.api;

import com.tcs.tmusic.core.music.meta.MetaData;

public interface WithMetaData {

    MetaData getMeta();

    boolean isMetaLoaded();
}
