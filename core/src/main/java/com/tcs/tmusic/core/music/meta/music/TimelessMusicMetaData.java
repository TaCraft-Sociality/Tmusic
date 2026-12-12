package com.tcs.tmusic.core.music.meta.music;

import com.tcs.tmusic.core.api.JsonParser;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.music.MusicTimestamp;

public class TimelessMusicMetaData implements MusicMetaData {

    private final String author;
    private String title;
    private final String source;
    private String headPictureUrl = "";
    /** Player who requested this track (server-wide agent queue). */
    private String requester = "";

    public TimelessMusicMetaData(String author, String title, String source) {
        this.author = author;
        this.title = title;
        this.source = source;
    }

    public TimelessMusicMetaData(String author, String title, String source, String headPictureUrl) {
        this(author, title, source);
        this.headPictureUrl = headPictureUrl;
    }

    @Override
    public String author() {
        return this.author;
    }

    @Override
    public String title() {
        return this.title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    @Override
    public String getSource() {
        return this.source;
    }

    @Override
    public MusicTimestamp getDuration() {
        return null;
    }

    @Override
    public String headPictureUrl() {
        return this.headPictureUrl;
    }

    public void setHeadPictureUrl(String s) {
        this.headPictureUrl = s;
    }

    public String getRequester() {
        return requester;
    }

    public void setRequester(String requester) {
        this.requester = requester == null ? "" : requester;
    }

    @Override
    public JsonParser<MusicMetaData> getJsonParser() {
        return MusicJsonParsers.TIMELESS_META;
    }
}
