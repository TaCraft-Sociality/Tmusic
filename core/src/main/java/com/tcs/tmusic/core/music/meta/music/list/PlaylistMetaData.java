package com.tcs.tmusic.core.music.meta.music.list;

import com.tcs.tmusic.core.music.meta.MetaData;

public record PlaylistMetaData(String author, String title, String createTime, String description) implements MetaData {
    public static PlaylistMetaData EMPTY = new PlaylistMetaData("", "", "", "");
}
