package com.tcs.tmusic.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.util.Pair;
import com.tcs.tmusic.network.ClientMusicNetworkHandler;
import com.tcs.tmusic.screen.widget.ConcertoListWidget;
import com.tcs.tmusic.screen.widget.MusicWithUUIDListWidget;

import java.util.UUID;

public class MusicConfirmationScreen extends ConcertoScreen {

    private MusicWithUUIDListWidget widget;

    public MusicConfirmationScreen(Screen parent) {
        super(Component.translatable("tmusic.screen.confirmation"), parent);
    }

    public void refresh() {
        this.widget.reset(ClientMusicNetworkHandler.WAIT_CONFIRMATION.entrySet().stream().map(
                entry -> Pair.of(entry.getValue().music, entry.getKey())).toList(), null);
    }

    @Override
    protected void init() {
        super.init();
        this.widget = new MusicWithUUIDListWidget(this.width, this.height - 55, 20, 18);
        this.refresh();
        this.addWidget(this.widget);
        int actionX = this.standardContentX();
        int actionY = this.standardBottomActionY();
        int actionWidth = (this.standardContentWidth() - STANDARD_ACTION_GAP * 3) / 4;

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.accept"), button -> {
            LocalPlayer player = Minecraft.getInstance().player;
            ConcertoListWidget<Pair<Music, UUID>>.Entry entry = this.widget.getSelected();
            if (player != null && entry != null) {
                player.connection.sendCommand("sharemusic accept " + entry.item.getSecond());
                this.widget.removeEntryFromTop(entry);
            }
        }).pos(actionX, actionY).size(actionWidth, 20).build());

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.reject"), button -> {
            LocalPlayer player = Minecraft.getInstance().player;
            ConcertoListWidget<Pair<Music, UUID>>.Entry entry = this.widget.getSelected();
            if (player != null && entry != null) {
                player.connection.sendCommand("sharemusic reject " + entry.item.getSecond());
                this.widget.removeEntryFromTop(entry);
            }
        }).pos(actionX + actionWidth + STANDARD_ACTION_GAP, actionY).size(actionWidth, 20).build());

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.reject.all"), button -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand("sharemusic reject all");
                this.widget.clear();
            }
        }).pos(actionX + (actionWidth + STANDARD_ACTION_GAP) * 2, actionY).size(actionWidth, 20).build());

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.refresh"), button -> this.refresh())
                .pos(actionX + (actionWidth + STANDARD_ACTION_GAP) * 3, actionY)
                .size(this.standardContentRight() - actionX - (actionWidth + STANDARD_ACTION_GAP) * 3, 20).build());
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor matrices, int mouseX, int mouseY, float delta) {
        super.extractRenderState(matrices, mouseX, mouseY, delta);
        this.widget.extractRenderState(matrices, mouseX, mouseY, delta);
    }
}
