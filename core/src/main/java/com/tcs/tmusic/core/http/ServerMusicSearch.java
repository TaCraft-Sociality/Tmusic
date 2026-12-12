package com.tcs.tmusic.core.http;

import com.google.gson.JsonArray;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.enums.SearchType;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.list.Playlist;

import java.util.List;
import java.util.Locale;

/**
 * Server-side proxy for music search. The client never talks to a music
 * platform directly: it sends a keyword here and the server performs the
 * lookup with its own account/cookies. Only Netease Cloud is exposed.
 */
public final class ServerMusicSearch {

    private ServerMusicSearch() {
    }

    /**
     * Performs a server-side search and serializes the results so they can be
     * sent back to the client. Results use the same JSON format as
     * {@link MusicJsonParsers#to(Music)} / {@link MusicJsonParsers#toPlaylist(Playlist)},
     * which the client already knows how to deserialize.
     */
    public static JsonArray search(String typeName, String keyword, int page) {
        JsonArray result = new JsonArray();
        if (keyword == null || keyword.isBlank()) return result;

        SearchType type;
        try {
            type = SearchType.valueOf(typeName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return result;
        }

        try {
            NeteaseCloudApiClient client = NeteaseCloudApiClient.INSTANCE;
            switch (type) {
                case MUSIC -> {
                    List<Music> musics = client.searchMusic(keyword, page);
                    for (Music music : musics) {
                        var json = MusicJsonParsers.to(music, true);
                        if (json != null) result.add(json);
                    }
                }
                case PLAYLIST -> {
                    List<? extends Playlist> playlists = client.searchPlaylist(keyword, page);
                    for (Playlist playlist : playlists) {
                        var json = MusicJsonParsers.toPlaylist(playlist, true);
                        if (json != null) result.add(json);
                    }
                }
                case ALBUM -> {
                    List<? extends Playlist> albums = client.searchAlbum(keyword, page);
                    for (Playlist album : albums) {
                        var json = MusicJsonParsers.toPlaylist(album, true);
                        if (json != null) result.add(json);
                    }
                }
            }
        } catch (Exception e) {
            Concerto.getLogger().warn("Server-side music search failed for '{}': {}", keyword, e.getMessage());
        }
        return result;
    }
}
