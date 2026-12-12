package com.tcs.tmusic.screen;

import net.minecraft.server.permissions.Permissions;
import com.mojang.blaze3d.Blaze3D;
import java.net.URI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.config.PresetPlaylistsConfig;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.screen.netease.NeteaseCloudSearchScreen;

public class ConcertoIndexScreen extends ConcertoScreen {
    private static final int SECTION_LABEL_COLOR = 0xffa0a0a0;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_GAP = 4;
    private static final int COLUMN_GAP = 4;

    private int contentX;
    private int contentWidth;
    private int onlineMusicY;
    private int serverActionsY;

    public ConcertoIndexScreen(Screen parent) {
        super(Component.translatable("tmusic.screen.index.title"), parent);
    }

    @Override
    protected void init() {
        super.init();
        this.contentWidth = Math.min(460, this.standardContentWidth());
        this.contentX = (this.width - this.contentWidth) / 2;
        int buttonWidth = (this.contentWidth - COLUMN_GAP) / 2;
        int leftX = this.contentX;
        int rightX = leftX + buttonWidth + COLUMN_GAP;
        int myPlaybackY = 33;
        this.onlineMusicY = myPlaybackY + BUTTON_HEIGHT * 2 + ROW_GAP * 2 + 9;
        this.serverActionsY = this.onlineMusicY + BUTTON_HEIGHT * 2 + ROW_GAP * 2 + 9;

        this.addButton(Component.translatable("tmusic.screen.main_list"), leftX, myPlaybackY, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new MainPlaylistScreen(this)));
        this.addButton(Component.translatable("tmusic.screen.local_playlists"), rightX, myPlaybackY, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new PlaylistListScreen(
                        Component.translatable("tmusic.screen.local_playlists"), this,
                        java.util.List.of())));
        this.addButton(Component.translatable("tmusic.screen.add_music"), leftX, myPlaybackY + BUTTON_HEIGHT + ROW_GAP, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new AddMusicScreen(this)));
        this.addButton(Component.translatable("tmusic.screen.options"), rightX, myPlaybackY + BUTTON_HEIGHT + ROW_GAP, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new ConcertoOptionsScreen(this)));

        this.addButton(Component.translatable("tmusic.screen.search.163"), leftX, this.onlineMusicY, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new NeteaseCloudSearchScreen(this)));

        LocalPlayer player = Minecraft.getInstance().player;
        boolean serverAvailable = player != null && ConcertoClient.isServerAvailable();
        this.addButton(Component.translatable("tmusic.screen.preset_radios"), leftX, this.serverActionsY, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new PresetRadiosScreen(this))).active = serverAvailable;
        this.addButton(Component.translatable("tmusic.screen.audition"), rightX, this.serverActionsY, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new MusicAuditionScreen(this))).active =
                serverAvailable && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        this.addButton(Component.translatable("tmusic.screen.confirmation"), leftX,
                this.serverActionsY + BUTTON_HEIGHT + ROW_GAP, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new MusicConfirmationScreen(this)));
        this.addButton(Component.translatable("tmusic.screen.rooms"), rightX,
                this.serverActionsY + BUTTON_HEIGHT + ROW_GAP, buttonWidth,
                button -> Minecraft.getInstance().gui.setScreen(new MusicRoomsScreen(this))).active = serverAvailable;

        Component reportBugs = Component.translatable("tmusic.report_bugs");
        int reportWidth = this.font.width(reportBugs);
        this.addRenderableWidget(new PlainTextButton(this.contentX + this.contentWidth - reportWidth, this.height - 14,
                reportWidth, this.font.lineHeight, reportBugs,
                button -> Blaze3D.openUri(URI.create("https://github.com/GregTaoo/Concerto/issues")), this.font));

        if (this.minecraft != null && MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_ROOM) {
            String uuid = MusicRoom.CLIENT_ROOM.uuid.toString();
            Component text = Component.translatable("tmusic.screen.in_music_room", uuid);
            int textWidth = this.font.width(text);
            this.addRenderableWidget(new PlainTextButton(
                    (this.width - textWidth) / 2, this.serverActionsY + BUTTON_HEIGHT * 2 + ROW_GAP + 9,
                    textWidth, this.font.lineHeight, text,
                    button -> this.minecraft.keyboardHandler.setClipboard(uuid), this.font));
        }
    }

    private Button addButton(Component text, int x, int y, int width, Button.OnPress onPress) {
        return this.addRenderableWidget(Button.builder(text, onPress).pos(x, y).size(width, BUTTON_HEIGHT).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor matrices, int mouseX, int mouseY, float delta) {
        super.extractRenderState(matrices, mouseX, mouseY, delta);
        matrices.text(this.font, Component.translatable("tmusic.screen.section.my_playback"),
                this.contentX, 22, SECTION_LABEL_COLOR, false);
        matrices.text(this.font, Component.translatable("tmusic.screen.section.online_music"),
                this.contentX, this.onlineMusicY - 11, SECTION_LABEL_COLOR, false);
        matrices.text(this.font, Component.translatable("tmusic.screen.section.server_management"),
                this.contentX, this.serverActionsY - 11, SECTION_LABEL_COLOR, false);
        if (MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT) {
            matrices.centeredText(this.font, Component.translatable("tmusic.screen.in_music_agent"), this.width / 2,
                    this.serverActionsY + BUTTON_HEIGHT * 2 + ROW_GAP + 9, 0xffffffff);
        }
    }
}
