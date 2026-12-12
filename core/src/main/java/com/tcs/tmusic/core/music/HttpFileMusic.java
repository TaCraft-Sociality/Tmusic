package com.tcs.tmusic.core.music;

import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.CacheableMusic;
import com.tcs.tmusic.core.api.JsonParser;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.api.MusicSourceNotFoundException;
import com.tcs.tmusic.core.enums.Sources;
import com.tcs.tmusic.core.http.HttpURLInputStream;
import com.tcs.tmusic.core.music.meta.music.TimelessMusicMetaData;
import com.tcs.tmusic.core.util.FileUtil;
import com.tcs.tmusic.core.util.HttpUtil;

import java.io.InputStream;
import java.net.URI;

public class HttpFileMusic extends PathFileMusic implements CacheableMusic {

    public HttpFileMusic(String rawPath) {
        super(rawPath);
    }

    @Override
    public InputStream getMusicSource() throws MusicSourceNotFoundException {
        try {
            return FileUtil.createBuffered(new HttpURLInputStream(URI.create(this.getRawPath()).toURL()));
        } catch (Exception e) {
            throw new MusicSourceNotFoundException(e);
        }
    }

    @Override
    public void load() {
        this.setMusicMeta(new TimelessMusicMetaData(
                Concerto.getCoreBridge().getTranslatable("tmusic.unknown"), this.getRawPath(),
                Sources.INTERNET.getName()
        ));
        super.load();
    }

    @Override
    public JsonParser<Music> getJsonParser() {
        return MusicJsonParsers.HTTP_FILE;
    }

    @Override
    public String getSuffix() {
        String suffix = HttpUtil.getSuffix(URI.create(this.getRawPath()).getPath());
        return suffix.contains("/") ? "mp3" : suffix;
    }

    @Override
    public Music getMusic() {
        return this;
    }
}
