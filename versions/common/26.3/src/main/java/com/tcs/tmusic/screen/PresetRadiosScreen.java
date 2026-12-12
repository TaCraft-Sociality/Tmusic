package com.tcs.tmusic.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.api.WithMetaData;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.screen.widget.ConcertoListWidget;
import com.tcs.tmusic.screen.widget.MetadataListWidget;

public class PresetRadiosScreen extends ConcertoScreen {

    private MetadataListWidget<Playlist> playlistList;

    private <T extends WithMetaData> MetadataListWidget<T> initWidget() {
        return new MetadataListWidget<>(this.width, this.height - 55, 20, 18) {
            @Override
            public void onDoubleClicked(ConcertoListWidget<T>.Entry entry) {
                Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen((Playlist) entry.item, PresetRadiosScreen.this));
            }
        };
    }

    public PresetRadiosScreen(Screen parent) {
        super(Component.translatable("tmusic.screen.preset_radios"), parent);
    }

    public void reset() {
        this.playlistList.reset(ConcertoClient.presetRadios, null);
    }

    @Override
    protected void init() {
        super.init();
        this.playlistList = this.initWidget();
        this.reset();
        this.addWidget(this.playlistList);
        this.addRenderableWidget(this.playlistList);

        int y = this.standardBottomActionY();
        int buttonW = (this.standardContentWidth() - STANDARD_ACTION_GAP) / 2;
        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.screen.info"), button -> {
            ConcertoListWidget<Playlist>.Entry entry = this.playlistList.getSelected();
            if (entry != null) {
                Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen(entry.item, this));
            }
        }).pos(this.standardContentX(), y).size(buttonW, 20).build());

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.refresh"), button -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand("tmusic-server fetch-radios");
            }
        }).pos(this.standardContentX() + buttonW + STANDARD_ACTION_GAP, y)
                .size(this.standardContentRight() - this.standardContentX() - buttonW - STANDARD_ACTION_GAP, 20).build());
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor matrices, int mouseX, int mouseY, float delta) {
        super.extractRenderState(matrices, mouseX, mouseY, delta);
        this.playlistList.extractRenderState(matrices, mouseX, mouseY, delta);
    }
}
