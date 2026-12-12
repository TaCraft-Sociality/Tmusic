package com.tcs.tmusic.core.music.list;

import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.meta.music.list.PlaylistMetaData;
import com.tcs.tmusic.core.util.Pair;

import java.util.ArrayList;

public class FixedPlaylist extends Playlist {

    public FixedPlaylist(ArrayList<Music> list, PlaylistMetaData meta, boolean isAlbum) {
        super(list, meta, isAlbum);
    }

    @Override
    public boolean isLoaded() {
        this.loaded = true;
        return true;
    }

    @Override
    public void load() {
        this.loaded = true;
    }

    @Override
    Pair<ArrayList<Music>, PlaylistMetaData> loadData() {
        return null;
    }
}
