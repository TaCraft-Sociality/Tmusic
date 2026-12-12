package com.tcs.tmusic.screen;

import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.api.UnsafeMusicException;
import com.tcs.tmusic.core.music.LocalFileMusic;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.core.player.MusicPlayerHandler;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public abstract class ApplyDraggedFileScreen extends ConcertoScreen {

    public ApplyDraggedFileScreen(Component title, Screen parent) {
        super(title, parent);
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        String message = paths.stream().map(Path::getFileName).map(Path::toString).collect(Collectors.joining(", "));
        this.minecraft.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                MusicPlayerHandler.INSTANCE.addMusicAsync(() -> {
                    ArrayList<Music> list = new ArrayList<>();
                    paths.forEach(path -> {
                        File file = path.toFile();
                        try {
                            if (file.isDirectory()) {
                                list.addAll(LocalFileMusic.getMusicsInFolder(file));
                            } else if (path.toString().toLowerCase().endsWith(".json")) {
                                try (FileInputStream inputStream = new FileInputStream(file)) {
                                    Playlist playlist = MusicJsonParsers.fromPlaylist(new String(inputStream.readAllBytes()));
                                    if (playlist != null) list.addAll(playlist.getList());
                                }
                            } else {
                                list.add(new LocalFileMusic(file.getAbsolutePath()));
                            }
                        } catch (IOException e) {
                            this.displayAlert(Component.literal(e.getMessage()));
                        } catch (UnsafeMusicException e) {
                            this.displayAlert(Component.translatable("tmusic.error.invalid_path"));
                        }
                    });
                    return list;
                }, true, () -> {
                    if (this instanceof MainPlaylistScreen screen) {
                        screen.toggleSearch();
                    }
                });
            }
            this.minecraft.gui.setScreen(this);
        }, Component.translatable("tmusic.drag_confirm"), Component.literal(message)));
    }
}
