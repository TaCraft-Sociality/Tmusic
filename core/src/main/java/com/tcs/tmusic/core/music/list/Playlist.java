package com.tcs.tmusic.core.music.list;

import com.tcs.tmusic.core.api.LazyLoadable;
import com.tcs.tmusic.core.api.WithMetaData;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.meta.music.list.PlaylistMetaData;
import com.tcs.tmusic.core.util.Pair;

import java.util.ArrayList;

public abstract class Playlist implements LazyLoadable, WithMetaData {

    protected ArrayList<Music> list = new ArrayList<>();

    protected PlaylistMetaData meta;

    protected boolean loaded = false, isAlbum;

    public Playlist(boolean isAlbum) {
        this.isAlbum = isAlbum;
    }

    public Playlist(ArrayList<Music> list, PlaylistMetaData meta, boolean isAlbum) {
        this(isAlbum);
        this.list = list;
        this.meta = meta;
        this.loaded = true;
    }

    public Playlist(Pair<ArrayList<Music>, PlaylistMetaData> pair, boolean isAlbum) {
        this(pair.getFirst(), pair.getSecond(), isAlbum);
    }

    public boolean isLoaded() {
        return this.loaded;
    }

    public boolean isMetaLoaded() {
        return this.loaded;
    }

    public boolean isAlbum() {
        return this.isAlbum;
    }

    abstract Pair<ArrayList<Music>, PlaylistMetaData> loadData();

    public void load() {
        if (this.loaded) return;
        Pair<ArrayList<Music>, PlaylistMetaData> data = this.loadData();
        this.list = data.getFirst();
        this.meta = data.getSecond();
        this.loaded = true;
    }

    public ArrayList<Music> getList() {
        if (!this.isLoaded()) this.load();
        return this.list;
    }

    public PlaylistMetaData getMeta() {
        if (!this.isLoaded()) this.load();
        return this.meta;
    }
}
