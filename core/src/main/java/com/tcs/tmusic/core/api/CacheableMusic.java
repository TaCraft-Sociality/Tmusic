package com.tcs.tmusic.core.api;

import com.tcs.tmusic.core.music.Music;

public interface CacheableMusic {

    String getSuffix();

    Music getMusic();
}
