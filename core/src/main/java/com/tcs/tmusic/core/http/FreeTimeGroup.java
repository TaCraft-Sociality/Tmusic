package com.tcs.tmusic.core.http;

import com.tcs.tmusic.core.music.Music;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A single imported idle playlist group (e.g. one Netease playlist/album). */
public class FreeTimeGroup {

    private final String id;
    private String name;
    private final List<Music> tracks = new ArrayList<>();
    /** Source persistence filename, so removal can delete the exact file even
     *  for legacy files without an id suffix. */
    private String sourceFileName;
    /** Original import link (e.g. Netease playlist/album URL) for refresh. */
    private String sourceUrl;

    public FreeTimeGroup(String id, String name) {
        this.id = id == null ? UUID.randomUUID().toString() : id;
        this.name = name == null ? "Untitled" : name;
    }

    public String getSourceFileName() {
        return sourceFileName;
    }

    public void setSourceFileName(String sourceFileName) {
        this.sourceFileName = sourceFileName;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
    }

    public static FreeTimeGroup create(String name) {
        return new FreeTimeGroup(UUID.randomUUID().toString(), name);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<Music> getTracks() {
        return tracks;
    }

    public void addAll(java.util.Collection<Music> musics) {
        this.tracks.addAll(musics);
    }

    public int size() {
        return tracks.size();
    }
}
