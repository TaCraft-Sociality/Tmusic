package com.tcs.tmusic.core.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.*;
import com.tcs.tmusic.core.enums.Sources;
import com.tcs.tmusic.core.http.HttpURLInputStream;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.music.lyrics.DefaultFormatLyrics;
import com.tcs.tmusic.core.music.lyrics.Lyrics;
import com.tcs.tmusic.core.music.meta.music.BasicMusicMetaData;
import com.tcs.tmusic.core.music.meta.music.MusicMetaData;
import com.tcs.tmusic.core.music.meta.music.UnknownMusicMeta;
import com.tcs.tmusic.core.util.FileUtil;
import com.tcs.tmusic.core.util.Pair;

import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public class NeteaseCloudMusic extends Music implements CacheableMusic, DynamicPath, Likeable {
    private final String id;
    private final Level level;
    private String rawPath, rawLyrics, rawSubLyrics, format;
    private volatile boolean trialNotified = false;

    public NeteaseCloudMusic(String id, Level level) {
        this.id = id;
        this.level = level;
    }

    public NeteaseCloudMusic(JsonObject object, Level level) {
        this.id = object.get("id").getAsString();
        this.level = level;
        this.setMusicMeta(parseMetaData(object));
    }

    @Override
    public InputStream getMusicSource() throws MusicSourceNotFoundException {
        try {
            return FileUtil.createBuffered(new HttpURLInputStream(URI.create(this.getRawPath()).toURL(), this::getRawPath));
        } catch (Exception e) {
            throw new MusicSourceNotFoundException(e);
        }
    }

    @Override
    public String getLink() {
        return "https://music.163.com/song?id=" + this.getId();
    }

    public String getRawPath() {
        DynamicPath.ResolvedPath resolvedPath = this.resolvePath();
        if (resolvedPath.trial() && !this.trialNotified) {
            this.trialNotified = true;
            Concerto.getCoreBridge().sendTranslatableToClientPlayer("tmusic.player.trial", false);
        }
        return resolvedPath.path();
    }

    @Override
    public DynamicPath.ResolvedPath resolvePath() {
        boolean trial = false;
        long trialDurationSeconds = 0L;
        try {
            JsonObject object = NeteaseCloudApiClient.INSTANCE.getMusicLink(this.id, this.level)
                    .getAsJsonArray("data").get(0).getAsJsonObject();
            this.rawPath = object.get("url").getAsString();
            this.rawPath = this.rawPath.isEmpty() ? null : this.rawPath;
            if (this.rawPath != null) {
                this.format = FileUtil.getSuffix(URI.create(this.rawPath).getPath());
                if (object.has("freeTrialInfo") && !object.get("freeTrialInfo").isJsonNull()) {
                    trial = true;
                    // freeTrialInfo.start/end are in SECONDS (e.g. 0..30).
                    // Use its length so the server advances when the preview actually
                    // ends instead of waiting for the full track duration.
                    try {
                        JsonObject trialInfo = object.getAsJsonObject("freeTrialInfo");
                        long start = trialInfo.has("start") ? trialInfo.get("start").getAsLong() : 0L;
                        long end = trialInfo.has("end") ? trialInfo.get("end").getAsLong() : 0L;
                        long seconds = end - start;
                        // Some mirrors report milliseconds; normalize if implausibly large.
                        if (seconds > 600L) seconds /= 1000L;
                        if (seconds > 0) trialDurationSeconds = Math.max(1L, seconds);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            this.rawPath = null;
            this.format = null;
        }
        // A trial clip with no usable window still needs a short advance time;
        // default to 30s so we never wait the full track length in silence.
        if (trial && trialDurationSeconds <= 0L) trialDurationSeconds = 30L;
        return new DynamicPath.ResolvedPath(this.rawPath, trial, trialDurationSeconds);
    }

    @Override
    public String getLastRawPath() {
        if (this.rawPath == null) return this.getRawPath();
        return this.rawPath;
    }

    @Override
    public String updateRawPath() {
        return this.getRawPath();
    }

    @Override
    public String getLastSuffix() {
        if (this.format == null) this.getRawPath();
        return this.format;
    }

    @Override
    public String getLastLyrics() {
        if (this.rawLyrics == null) this.getLyrics();
        return this.rawLyrics;
    }

    @Override
    public String getLastSubLyrics() {
        return this.rawSubLyrics;
    }

    @Override
    public Pair<Lyrics, Lyrics> getLyrics() {
        try {
            Pair<String, String> pair = NeteaseCloudApiClient.INSTANCE.getLyrics(this.id);
            this.rawLyrics = pair.getFirst();
            this.rawSubLyrics = pair.getSecond();
            Lyrics lyrics1 = new DefaultFormatLyrics().load(pair.getFirst());
            Lyrics lyrics2 = new DefaultFormatLyrics().load(pair.getSecond());
            return Pair.of(lyrics1.isEmpty() ? null : lyrics1, lyrics2.isEmpty() ? null : lyrics2);
        } catch (Exception e) {
            return null;
        }
    }

    public static MusicMetaData parseMetaData(JsonObject object) {
        String name = object.get("name").getAsString();
        long duration = object.get("dt").getAsLong();
        JsonArray authors = object.getAsJsonArray("ar");
        List<String> authorList = new ArrayList<>();
        authors.forEach(element -> {
            JsonElement nameElement = element.getAsJsonObject().get("name");
            if (!nameElement.isJsonNull()) authorList.add(nameElement.getAsString());
        });
        JsonObject album = object.getAsJsonObject("al");
        String headPic = "";
        if (!album.isJsonNull()) {
            JsonElement element = album.get("picUrl");
            if (element != null && !element.isJsonNull()) headPic = element.getAsString();
        }
        return new BasicMusicMetaData(String.join(", ", authorList), name,
                Sources.NETEASE_CLOUD.getName(), duration, headPic);
    }

    @Override
    public void load() {
        try {
            JsonObject object = NeteaseCloudApiClient.INSTANCE.getMusicDetail(this.id)
                    .getAsJsonArray("songs").get(0).getAsJsonObject();
            this.setMusicMeta(parseMetaData(object));
        } catch (Exception e) {
            this.setMusicMeta(new UnknownMusicMeta(Sources.NETEASE_CLOUD.getName()));
        }
        super.load();
    }

    @Override
    public JsonParser<Music> getJsonParser() {
        return MusicJsonParsers.NETEASE_CLOUD;
    }

    public String getId() {
        return this.id;
    }

    public Level getLevel() {
        return this.level;
    }

    @Override
    public String getSuffix() {
        return this.getLastSuffix();
    }

    @Override
    public Music getMusic() {
        return this;
    }

    @Override
    public boolean likeIt() {
        return NeteaseCloudApiClient.LOCAL_USER.likeMusic(this);
    }

    @Override
    public boolean dislikeIt() {
        return NeteaseCloudApiClient.LOCAL_USER.dislikeMusic(this);
    }

    @Override
    public boolean equals(Object obj) {
        return (obj instanceof NeteaseCloudMusic music) && music.level == this.level && music.id.equals(this.id);
    }

    public enum Level implements SimpleStringIdentifiable {
        STANDARD,
        HIGHER,
        EXHIGH,
        LOSSLESS,
        HIRES
    }
}
