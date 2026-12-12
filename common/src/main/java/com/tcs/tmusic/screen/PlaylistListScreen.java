package com.tcs.tmusic.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.screen.widget.ConcertoListWidget;
import com.tcs.tmusic.screen.widget.MetadataListWidget;

import java.util.List;

public class PlaylistListScreen extends ConcertoScreen {
    private final List<Playlist> playlists;
    private MetadataListWidget<Playlist> playlistList;

    public PlaylistListScreen(Component title, Screen parent, List<Playlist> playlists) {
        super(title, parent);
        this.playlists = playlists;
    }

    @Override
    protected void init() {
        super.init();
        this.playlistList = new MetadataListWidget<>(this.width, this.height - 55, 20, 18) {
            @Override
            public void onDoubleClicked(ConcertoListWidget<Playlist>.Entry entry) {
                Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen(entry.item, PlaylistListScreen.this));
            }
        };
        this.playlistList.reset(this.playlists, null, "");

        this.addRenderableWidget(this.playlistList);
        this.addWidget(this.playlistList);

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.screen.info"), button -> {
            ConcertoListWidget<Playlist>.Entry entry = this.playlistList.getSelected();
            if (entry != null) {
                Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen(entry.item, this));
            }
        }).pos(this.standardContentX(), this.standardBottomActionY())
                .size(this.standardContentWidth(), 20).build());
    }

}
