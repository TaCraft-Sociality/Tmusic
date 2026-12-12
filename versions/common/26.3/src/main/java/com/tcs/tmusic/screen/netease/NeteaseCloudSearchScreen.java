package com.tcs.tmusic.screen.netease;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.api.WithMetaData;
import com.tcs.tmusic.core.enums.SearchType;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.core.player.MusicPlayerHandler;
import com.tcs.tmusic.core.player.PlayerPermissions;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.network.ClientMusicNetworkHandler;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.screen.MusicInfoScreen;
import com.tcs.tmusic.screen.PageScreen;
import com.tcs.tmusic.screen.PlaylistPreviewScreen;
import com.tcs.tmusic.screen.widget.ConcertoListWidget;
import com.tcs.tmusic.screen.widget.MetadataListWidget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NeteaseCloudSearchScreen extends PageScreen {
    public static String DEFAULT_KEYWORD = "";
    private MetadataListWidget<Music> musicList;
    private MetadataListWidget<Playlist> playlistList;
    private MetadataListWidget<Playlist> albumList;
    private Map<SearchType, ConcertoListWidget<?>> listWidgetsMap = new HashMap<>();
    protected EditBox searchBox;
    private Button infoButton;
    private Button playButton;
    private Button addButton;
    private SearchType searchType = SearchType.MUSIC;

    private <T extends WithMetaData> MetadataListWidget<T> initListsWidget() {
        return new MetadataListWidget<>(this.width, this.height - 75, 40, 18) {
            @Override
            public void onDoubleClicked(ConcertoListWidget<T>.Entry entry) {
                try {
                    switch (NeteaseCloudSearchScreen.this.searchType) {
                        case MUSIC: {
                            if (PlayerPermissions.canModifyMusicList()) {
                                MusicPlayerHandler.INSTANCE.addMusicHereAsync((Music) entry.item, true, () -> {
                                });
                            }
                            break;
                        }
                        case PLAYLIST, ALBUM: {
                            Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen((Playlist) entry.item, NeteaseCloudSearchScreen.this));
                            break;
                        }
                    }
                } catch (ClassCastException e) {
                    ConcertoClient.LOGGER.error(e.getMessage());
                }
            }
        };
    }

    public NeteaseCloudSearchScreen(Screen parent) {
        super(Component.translatable("tmusic.screen.search.163"), parent);
    }

    private void search(String keyword, int page) {
        DEFAULT_KEYWORD = keyword;
        if (keyword.isEmpty()) return;
        SearchType type = this.searchType;
        // requestSearch handles server proxy + local fallback + timeout internally.
        ClientMusicNetworkHandler.requestSearch(type.name(), keyword, page, array -> applyResults(type, array));
    }

    private void applyResults(SearchType type, JsonArray array) {
        List<Music> musics = new ArrayList<>();
        List<Playlist> playlists = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) continue;
            if (type == SearchType.MUSIC) {
                Music music = MusicJsonParsers.from(element.getAsJsonObject(), true);
                if (music != null) musics.add(music);
            } else {
                Playlist playlist = MusicJsonParsers.fromPlaylist(element.getAsJsonObject(), true);
                if (playlist != null) playlists.add(playlist);
            }
        }
        switch (type) {
            case MUSIC -> this.musicList.reset(musics, null);
            case PLAYLIST -> this.playlistList.reset(playlists, null);
            case ALBUM -> this.albumList.reset(playlists, null);
        }
        this.listWidgetsMap.get(type).setScrollAmount(0);
    }

    private void toggleSearch() {
        this.page = 0;
        this.search(this.searchBox.getValue(), 0);
    }

    private void updateSearchType(SearchType type) {
        try {
            this.removeWidget(this.listWidgetsMap.get(this.searchType));
        } catch (NullPointerException ignored) {
        }
        this.addWidget(this.listWidgetsMap.get(type));
        this.searchType = type;
        this.infoButton.active = type == SearchType.MUSIC;
        this.updateActionButtons();
        this.toggleSearch();
    }

    private void updateActionButtons() {
        boolean canModifyMusicList = PlayerPermissions.canModifyMusicList();
        if (this.playButton != null) {
            boolean requestInAgent = this.searchType == SearchType.MUSIC
                    && MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT;
            this.playButton.active = canModifyMusicList || requestInAgent;
            this.playButton.setMessage(Component.translatable(requestInAgent
                    ? "tmusic.screen.request" : "tmusic.screen.play"));
        }
        if (this.addButton != null) {
            this.addButton.active = canModifyMusicList;
        }
    }

    @Override
    public void onPageTurned(int page) {
        this.search(this.searchBox.getValue(), page);
    }

    @Override
    protected void init() {
        super.init();
        int actionX = this.actionBarX();
        int actionWidth = (this.actionBarWidth() - STANDARD_ACTION_GAP * 2) / 3;
        this.musicList = this.initListsWidget();
        this.playlistList = this.initListsWidget();
        this.albumList = this.initListsWidget();

        this.listWidgetsMap = Map.of(
                SearchType.MUSIC, this.musicList,
                SearchType.PLAYLIST, this.playlistList,
                SearchType.ALBUM, this.albumList
        );

        int searchX = this.standardContentX();
        int searchButtonX = this.standardContentRight() - 52;
        int searchTypeX = searchButtonX - STANDARD_ACTION_GAP - 65;
        this.searchBox = new EditBox(this.font, searchX, 17, searchTypeX - STANDARD_ACTION_GAP - searchX, 20,
                this.searchBox, Component.translatable("tmusic.screen.search"));
        this.addWidget(this.searchBox);
        this.addRenderableWidget(this.searchBox);
        this.searchBox.setValue(DEFAULT_KEYWORD);

        this.infoButton = Button.builder(Component.translatable("tmusic.screen.info"), button -> {
            ConcertoListWidget<Music>.Entry entry = this.musicList.getSelected();
            if (entry != null) {
                Minecraft.getInstance().gui.setScreen(new MusicInfoScreen(entry.item, this));
            }
        }).pos(actionX + (actionWidth + STANDARD_ACTION_GAP) * 2, this.bottomBarY())
                .size(this.actionBarWidth() - (actionWidth + STANDARD_ACTION_GAP) * 2, 20).build();
        this.addRenderableWidget(this.infoButton);

        this.updateSearchType(this.searchType);

        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.screen.search"),
                button -> this.toggleSearch()).pos(searchButtonX, 17).size(52, 20).build());

        this.addRenderableWidget(CycleButton.builder((SearchType type) -> Component.literal(type.getName()), this.searchType)
                .withValues(SearchType.values()).create(
                        searchTypeX, 17, 65, 20, Component.translatable("tmusic.search_type"),
                        (widget, type) -> this.updateSearchType(type)));

        this.playButton = Button.builder(Component.translatable("tmusic.screen.play"), button -> {
            switch (this.searchType) {
                case MUSIC: {
                    ConcertoListWidget<Music>.Entry entry = this.musicList.getSelected();
                    if (entry != null) {
                        if (MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT) {
                            ServerMusicAgentManager.clientAddMusic(entry.item);
                        } else {
                            MusicPlayerHandler.INSTANCE.addMusicHereAsync(entry.item, true);
                        }
                    }
                }
                case PLAYLIST: {
                    ConcertoListWidget<Playlist>.Entry entry = this.playlistList.getSelected();
                    if (entry != null) {
                        Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen(entry.item, this));
                    }
                }
                case ALBUM: {
                    ConcertoListWidget<Playlist>.Entry entry = this.albumList.getSelected();
                    if (entry != null) {
                        Minecraft.getInstance().gui.setScreen(new PlaylistPreviewScreen(entry.item, this));
                    }
                }
            }
        }).pos(actionX + actionWidth + STANDARD_ACTION_GAP, this.bottomBarY()).size(actionWidth, 20).build();
        this.addRenderableWidget(this.playButton);

        this.addButton = Button.builder(Component.translatable("tmusic.screen.add"), button -> {
            switch (this.searchType) {
                case MUSIC: {
                    ConcertoListWidget<Music>.Entry entry = this.musicList.getSelected();
                    if (entry != null) {
                        MusicPlayerHandler.INSTANCE.addMusicAsync(entry.item, false);
                    }
                }
                case PLAYLIST: {
                    ConcertoListWidget<Playlist>.Entry entry = this.playlistList.getSelected();
                    if (entry != null) {
                        MusicPlayerHandler.INSTANCE.addMusicAsync(() -> entry.item.getList(), false);
                    }
                }
                case ALBUM: {
                    ConcertoListWidget<Playlist>.Entry entry = this.albumList.getSelected();
                    if (entry != null) {
                        MusicPlayerHandler.INSTANCE.addMusicAsync(() -> entry.item.getList(), false);
                    }
                }
            }
        }).pos(actionX, this.bottomBarY()).size(actionWidth, 20).build();
        this.addRenderableWidget(this.addButton);

        this.updateActionButtons();
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor matrices, int mouseX, int mouseY, float delta) {
        super.extractRenderState(matrices, mouseX, mouseY, delta);
        switch (this.searchType) {
            case PLAYLIST -> this.playlistList.extractRenderState(matrices, mouseX, mouseY, delta);
            case MUSIC -> this.musicList.extractRenderState(matrices, mouseX, mouseY, delta);
            case ALBUM -> this.albumList.extractRenderState(matrices, mouseX, mouseY, delta);
        }
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (super.keyPressed(event)) {
            return true;
        }
        if (event.isConfirmation() && this.searchBox.isHoveredOrFocused()) {
            this.toggleSearch();
            return true;
        }
        return this.searchBox.keyPressed(event);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent event) {
        return this.searchBox.charTyped(event);
    }
}
