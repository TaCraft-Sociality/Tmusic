package com.tcs.tmusic.screen.modern.pane;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.api.WithMetaData;
import com.tcs.tmusic.core.enums.SearchType;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.core.music.meta.music.MusicMetaData;
import com.tcs.tmusic.core.player.MusicPlayerHandler;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.util.Pair;
import com.tcs.tmusic.network.ClientMusicNetworkHandler;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.screen.modern.ConcertoWorkspaceScreen.OnlineSource;
import com.tcs.tmusic.screen.modern.compat.UiGraphics;
import com.tcs.tmusic.screen.modern.ui.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minimal, Minecraft-natural Music Library & Online Platforms pane.
 */
public class LibraryPane implements WorkspacePane {

    private enum SubMode { SEARCH, MY_PLAYLISTS }

    private static OnlineSource LAST_SOURCE = OnlineSource.NETEASE;

    private final WorkspaceHost host;
    private final List<Pair<UiRect, Runnable>> clicks = new ArrayList<>();
    private final List<WithMetaData> items = new ArrayList<>();

    private OnlineSource source = LAST_SOURCE;
    private SubMode subMode = SubMode.SEARCH;
    private SearchType searchType = SearchType.MUSIC;
    private int page = 0;

    private Playlist previewPlaylist = null;
    private final List<Music> previewTracks = new ArrayList<>();
    private volatile boolean loading = false;
    private final UiScrollbar scrollbar = new UiScrollbar();
    private int selectedIndex = -1;
    private int lastClickedIndex = -1;
    private long lastClickTime = 0;

    private EditBox searchBox;
    private UiRect viewport = new UiRect(0, 0, 0, 0);

    public LibraryPane(WorkspaceHost host) {
        this.host = host;
    }

    public void openPlaylistInline(Playlist playlist) {
        this.previewPlaylist = playlist;
        this.previewTracks.clear();
        this.scrollbar.reset();
        this.selectedIndex = -1;
        this.loading = true;
        if (this.searchBox != null) this.searchBox.setValue("");
        playlist.load(() -> Minecraft.getInstance().execute(() -> {
            this.previewTracks.clear();
            this.previewTracks.addAll(playlist.getList());
            this.loading = false;
        }));
    }

    @Override
    public void onActivate(WorkspaceHost host) {
        String prev = this.searchBox != null ? this.searchBox.getValue() : "";
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 140, 12,
                Component.translatable("tmusic.screen.search"));
        this.searchBox.setMaxLength(128);
        this.searchBox.setValue(prev);
        host.registerEditBox(this.searchBox);
    }

    @Override
    public void onDeactivate(WorkspaceHost host) {
        if (this.searchBox != null) {
            host.removeEditBox(this.searchBox);
            this.searchBox = null;
        }
    }

    // Local platform login has been removed; the server provides search and
    // playback. These helpers are kept as no-ops so the surrounding UI compiles.
    private boolean isLoggedIn() {
        return false;
    }

    private String accountName() {
        return "";
    }

    private void loadUserPlaylists() {
        // Personal playlists required a local login, which has been removed.
        this.items.clear();
    }

    private void switchSource(OnlineSource src) {
        this.source = src;
        LAST_SOURCE = src;
        this.previewPlaylist = null;
        this.page = 0;
        this.scrollbar.reset();
        this.selectedIndex = -1;
        this.items.clear();
        if (this.searchBox != null && !this.searchBox.getValue().isBlank()) {
            this.triggerSearch();
        }
    }

    private void triggerSearch() {
        if (this.searchBox == null) return;
        String kw = this.searchBox.getValue().trim();
        if (kw.isEmpty()) return;
        this.loading = true;
        this.selectedIndex = -1;
        this.scrollbar.reset();
        SearchType type = this.searchType;
        int p = this.page;

        ClientMusicNetworkHandler.requestSearch(type.name(), kw, p, array -> applySearchResults(type, array));
    }

    private void applySearchResults(SearchType type, JsonArray array) {
        List<WithMetaData> fetched = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) continue;
            if (type == SearchType.MUSIC) {
                Music music = MusicJsonParsers.from(element.getAsJsonObject(), true);
                if (music != null) fetched.add(music);
            } else {
                Playlist playlist = MusicJsonParsers.fromPlaylist(element.getAsJsonObject(), true);
                if (playlist != null) fetched.add(playlist);
            }
        }
        this.items.clear();
        this.items.addAll(fetched);
        this.loading = false;
    }

    @Override
    public void render(UiGraphics ui, UiRect bounds, int mouseX, int mouseY, float delta) {
        this.clicks.clear();
        UiRect inner = bounds.inset(0, UiTheme.SPACE_MD);

        if (this.previewPlaylist != null) {
            this.renderPlaylistPreview(ui, inner, mouseX, mouseY);
            return;
        }

        // Only one server-backed source; no source tabs or account controls.
        int y = inner.y();
        int nextY = y;
        {
            // Row 1: search sub-mode tab + right-aligned pagination (< 1 >)
            int sx = inner.x();
            String searchLbl = Component.translatable("tmusic.screen.search").getString();
            int sw = ui.fontWidth(searchLbl) + 12;
            UiRect sr = new UiRect(sx, nextY, sw, UiTheme.CONTROL_HEIGHT);
            ui.drawTab(sr, searchLbl, this.subMode == SubMode.SEARCH, sr.contains(mouseX, mouseY), true);
            this.clicks.add(Pair.of(sr, () -> {
                this.subMode = SubMode.SEARCH;
                this.page = 0;
                this.items.clear();
            }));
            sx += sw + 4;

            // Personal playlists / daily recommendations required a local login;
            // removed. Only server-backed search remains.

            // Right-aligned pagination: <  1  >
            UiRect nextBtn = new UiRect(inner.right() - 18, nextY, 18, UiTheme.CONTROL_HEIGHT);
            String pageStr = String.valueOf(this.page + 1);
            int pW = Math.max(18, ui.fontWidth(pageStr) + 8);
            UiRect pageRect = new UiRect(nextBtn.x() - pW, nextY, pW, UiTheme.CONTROL_HEIGHT);
            UiRect prevBtn = new UiRect(pageRect.x() - 18, nextY, 18, UiTheme.CONTROL_HEIGHT);

            boolean prevEnabled = this.page > 0;
            boolean prevHov = prevEnabled && prevBtn.contains(mouseX, mouseY);
            if (prevHov) ui.fill(prevBtn, UiTheme.SURFACE_HOVER);
            UiIcons.drawChevronLeft(ui, prevBtn.centerX(), prevBtn.centerY(),
                    !prevEnabled ? UiTheme.TEXT_DISABLED : (prevHov ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY));
            if (prevEnabled) {
                this.clicks.add(Pair.of(prevBtn, () -> {
                    this.page--;
                    if (this.subMode == SubMode.SEARCH) this.triggerSearch();
                    else this.loadUserPlaylists();
                }));
            }

            ui.drawCenteredEllipsizedText(pageStr, pageRect, UiTheme.TEXT_MUTED, false);

            boolean nextHov = nextBtn.contains(mouseX, mouseY);
            if (nextHov) ui.fill(nextBtn, UiTheme.SURFACE_HOVER);
            UiIcons.drawChevronRight(ui, nextBtn.centerX(), nextBtn.centerY(),
                    nextHov ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY);
            this.clicks.add(Pair.of(nextBtn, () -> {
                this.page++;
                if (this.subMode == SubMode.SEARCH) this.triggerSearch();
                else this.loadUserPlaylists();
            }));

            nextY += UiTheme.CONTROL_HEIGHT + 6;
        }

        // Row 3: Unified 20px Search Bar (aligned edge-to-edge)
        boolean showSearch = this.source != OnlineSource.LOCAL && this.subMode == SubMode.SEARCH;
        if (!showSearch && this.searchBox != null) {
            this.searchBox.setVisible(false);
            this.searchBox.active = false;
        }
        if (showSearch) {
            String goLbl = Component.translatable("tmusic.screen.search").getString();
            int goW = Math.max(46, ui.fontWidth(goLbl) + 14);
            UiRect goBtn = new UiRect(inner.right() - goW, nextY, goW, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(goBtn, goLbl, goBtn.contains(mouseX, mouseY), true, true);
            this.clicks.add(Pair.of(goBtn, () -> {
                this.page = 0;
                this.triggerSearch();
            }));

            String typeLbl = this.searchType.getName();
            int typeW = Math.max(46, ui.fontWidth(typeLbl) + 14);
            UiRect typeBtn = new UiRect(goBtn.x() - typeW - 4, nextY, typeW, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(typeBtn, typeLbl, typeBtn.contains(mouseX, mouseY), false, true);
            this.clicks.add(Pair.of(typeBtn, () -> {
                SearchType[] vals = SearchType.values();
                this.searchType = vals[(this.searchType.ordinal() + 1) % vals.length];
                this.page = 0;
                this.triggerSearch();
            }));

            UiRect inputRect = new UiRect(inner.x(), nextY, Math.max(60, typeBtn.x() - inner.x() - 4), UiTheme.CONTROL_HEIGHT);
            ui.drawInputBox(inputRect, this.searchBox, Component.translatable("tmusic.modern.search_hint").getString());
            nextY += UiTheme.CONTROL_HEIGHT + 8;
        }

        // Open scrollable results list
        this.viewport = new UiRect(inner.x(), nextY, inner.w(), Math.max(20, inner.bottom() - nextY));
        int rowH = 18;
        int contentH = this.items.size() * rowH;
        this.scrollbar.updateBounds(this.viewport, contentH);
        int scrollPx = this.scrollbar.scrollInt();

        ui.enableScissor(this.viewport);
        if (this.loading) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.loading").getString(),
                    this.viewport, UiTheme.TEXT_SECONDARY, false);
        } else if (this.items.isEmpty()) {
            String hint = this.source == OnlineSource.LOCAL
                    ? Component.translatable("tmusic.modern.local_playlists_empty").getString()
                    : (this.subMode == SubMode.MY_PLAYLISTS && !this.isLoggedIn()
                            ? Component.translatable("tmusic.screen.playlists.login_required").getString()
                            : Component.translatable("tmusic.modern.search_hint").getString());
            ui.drawCenteredEllipsizedText(hint, this.viewport, UiTheme.TEXT_MUTED, false);
        } else {
            for (int i = 0; i < this.items.size(); i++) {
                int ry = this.viewport.y() + i * rowH - scrollPx;
                if (ry + rowH < this.viewport.y() || ry > this.viewport.bottom()) continue;

                WithMetaData item = this.items.get(i);
                UiRect row = new UiRect(this.viewport.x(), ry, this.viewport.w() - 10, rowH);
                boolean hov = this.viewport.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
                if (hov || i == this.selectedIndex) {
                    ui.fill(row, i == this.selectedIndex ? UiTheme.SURFACE_ACTIVE : UiTheme.SURFACE_HOVER);
                }
                ui.fill(row.x(), row.bottom() - 1, row.right(), row.bottom(), UiTheme.ROW_DIVIDER);

                // Register row click FIRST so hover icons added after take priority!
                // Single-click selects the row; double-click opens playlist / plays track.
                int idx = i;
                this.clicks.add(Pair.of(row, () -> {
                    long now = System.currentTimeMillis();
                    if (idx == this.lastClickedIndex && now - this.lastClickTime < 350L) {
                        this.playItem(item);
                    }
                    this.selectedIndex = idx;
                    this.lastClickedIndex = idx;
                    this.lastClickTime = now;
                }));

                String title = item.getMeta() != null ? item.getMeta().title() : "...";
                String author = item.getMeta() != null ? item.getMeta().author() : "";
                boolean canSubmit = item instanceof Music && MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT;
                // Reserve width for text buttons: play / submit / info.
                int btnCount = 2 + (canSubmit ? 1 : 0);
                int textW = Math.max(40, row.w() - btnCount * 42 - 8);
                String line = title + (author.isEmpty() ? "" : " - " + author);
                ui.drawEllipsizedText(line, row.x() + 6, ui.textCenterY(row), textW,
                        i == this.selectedIndex ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY, false);

                if (hov || i == this.selectedIndex) {
                    int ay = row.centerY() - 9;
                    int bx = row.right() - btnCount * 42 - 2;
                    ui.drawButton(new UiRect(bx, ay, 40, 18), "播放",
                            new UiRect(bx, ay, 40, 18).contains(mouseX, mouseY), true, true);
                    this.clicks.add(Pair.of(new UiRect(bx, ay, 40, 18), () -> this.playItem(item)));
                    bx += 42;
                    if (canSubmit) {
                        final Music submitMusic = (Music) item;
                        UiRect subBtn = new UiRect(bx, ay, 40, 18);
                        ui.drawButton(subBtn, "加歌单", subBtn.contains(mouseX, mouseY), false, true);
                        this.clicks.add(Pair.of(subBtn, () -> {
                            ServerMusicAgentManager.clientSubmitShare(submitMusic);
                            this.host.showToast(Component.translatable("tmusic.share.submitted").getString());
                        }));
                        bx += 42;
                    }
                    UiRect infoBtn = new UiRect(bx, ay, 40, 18);
                    ui.drawButton(infoBtn, "信息", infoBtn.contains(mouseX, mouseY), false, true);
                    this.clicks.add(Pair.of(infoBtn, () -> this.inspectItem(item)));
                    bx += 42;
                }
            }
        }
        ui.disableScissor();
        this.scrollbar.render(ui, mouseX, mouseY);
    }

    private void renderPlaylistPreview(UiGraphics ui, UiRect inner, int mouseX, int mouseY) {
        int y = inner.y();
        String backLbl = Component.translatable("tmusic.modern.back").getString();
        int backW = Math.max(44, ui.fontWidth(backLbl) + 16);
        UiRect backBtn = new UiRect(inner.x(), y, backW, UiTheme.CONTROL_HEIGHT);
        ui.drawButton(backBtn, backLbl, backBtn.contains(mouseX, mouseY), false, true);
        this.clicks.add(Pair.of(backBtn, () -> {
            this.previewPlaylist = null;
            this.scrollbar.reset();
        }));

        // "Save to local" and "+ Add all" buttons removed: in server-wide mode
        // local playlist manipulation has no effect beyond this client.
        String plTitle = this.previewPlaylist.getMeta() != null ? this.previewPlaylist.getMeta().title() : "";
        int tw = Math.max(40, inner.right() - backBtn.right() - 12);
        ui.drawEllipsizedText(plTitle, backBtn.right() + 8, ui.textCenterY(backBtn), tw, UiTheme.TEXT_PRIMARY, true);

        int filterY = y + UiTheme.CONTROL_HEIGHT + 6;
        UiRect filterRect = new UiRect(inner.x(), filterY, inner.w(), UiTheme.CONTROL_HEIGHT);
        ui.drawInputBox(filterRect, this.searchBox, Component.translatable("tmusic.screen.search").getString());

        String filter = this.searchBox != null ? this.searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        List<Music> shown = new ArrayList<>();
        for (Music m : this.previewTracks) {
            MusicMetaData meta = m.getMeta();
            if (filter.isEmpty() || meta.title().toLowerCase(Locale.ROOT).contains(filter)
                    || meta.author().toLowerCase(Locale.ROOT).contains(filter)) {
                shown.add(m);
            }
        }

        int listTop = filterY + UiTheme.CONTROL_HEIGHT + 6;
        this.viewport = new UiRect(inner.x(), listTop, inner.w(), Math.max(20, inner.bottom() - listTop));

        int rowH = 18;
        int contentH = shown.size() * rowH;
        this.scrollbar.updateBounds(this.viewport, contentH);
        int scrollPx = this.scrollbar.scrollInt();

        ui.enableScissor(this.viewport);
        if (this.loading) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.loading").getString(),
                    this.viewport, UiTheme.TEXT_SECONDARY, false);
        } else {
            for (int i = 0; i < shown.size(); i++) {
                int ry = this.viewport.y() + i * rowH - scrollPx;
                if (ry + rowH < this.viewport.y() || ry > this.viewport.bottom()) continue;

                Music m = shown.get(i);
                MusicMetaData meta = m.getMeta();
                UiRect row = new UiRect(this.viewport.x(), ry, this.viewport.w() - 10, rowH);
                boolean hov = this.viewport.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
                if (hov) ui.fill(row, UiTheme.SURFACE_HOVER);
                ui.fill(row.x(), row.bottom() - 1, row.right(), row.bottom(), UiTheme.ROW_DIVIDER);

                int idx = i;
                this.clicks.add(Pair.of(row, () -> {
                    long now = System.currentTimeMillis();
                    if (idx == this.lastClickedIndex && now - this.lastClickTime < 350L) {
                        this.playItem(m);
                    }
                    this.lastClickedIndex = idx;
                    this.lastClickTime = now;
                }));

                boolean canSubmit = MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT;
                int btnCount = canSubmit ? 3 : 2;
                int idxW = Math.max(22, ui.fontWidth(String.valueOf(shown.size())) + 6);
                UiRect idxBox = new UiRect(row.x() + 4, row.y(), idxW, row.h());
                ui.drawCenteredText(String.valueOf(i + 1), idxBox.centerX(), ui.textCenterY(idxBox), UiTheme.TEXT_MUTED, false);
                int textX = idxBox.right() + 4;
                int textW = Math.max(40, row.right() - textX - btnCount * 40 - 4);
                String title = meta.title() != null ? meta.title() : "";
                String author = meta.author() != null ? meta.author() : "";
                ui.drawEllipsizedText(title + (author.isEmpty() ? "" : " - " + author),
                        textX, ui.textCenterY(row), textW, UiTheme.TEXT_PRIMARY, false);

                if (hov) {
                    int ay = row.y() + 1;
                    int bx = row.right() - btnCount * 40 - 2;
                    UiRect playBtn = new UiRect(bx, ay, 38, 16);
                    ui.drawButton(playBtn, "播放", playBtn.contains(mouseX, mouseY), true, true);
                    this.clicks.add(Pair.of(playBtn, () -> this.playItem(m)));
                    bx += 40;
                    if (canSubmit) {
                        UiRect subBtn = new UiRect(bx, ay, 38, 16);
                        ui.drawButton(subBtn, "加歌单", subBtn.contains(mouseX, mouseY), false, true);
                        this.clicks.add(Pair.of(subBtn, () -> {
                            ServerMusicAgentManager.clientSubmitShare(m);
                            this.host.showToast(Component.translatable("tmusic.share.submitted").getString());
                        }));
                        bx += 40;
                    }
                    UiRect infoBtn = new UiRect(bx, ay, 38, 16);
                    ui.drawButton(infoBtn, "信息", infoBtn.contains(mouseX, mouseY), false, true);
                    this.clicks.add(Pair.of(infoBtn, () -> this.host.openTrackInfo(m)));
                }
            }
        }
        ui.disableScissor();
        this.scrollbar.render(ui, mouseX, mouseY);
    }

    private void playItem(WithMetaData item) {
        if (item instanceof Music music) {
            if (MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT) {
                ServerMusicAgentManager.clientAddMusic(music);
            } else {
                MusicPlayerHandler.INSTANCE.addMusicHereAsync(music, true, () -> {
                    if (MusicPlayerHandler.INSTANCE.isPaused()) {
                        MusicPlayerHandler.INSTANCE.tryForcePause(false);
                    }
                });
            }
            this.host.showToast(Component.translatable("tmusic.modern.toast.playing", music.getMeta().title()).getString());
        } else if (item instanceof Playlist playlist) {
            this.openPlaylistInline(playlist);
        }
    }

    private void addItem(WithMetaData item) {
        if (item instanceof Music music) {
            MusicPlayerHandler.INSTANCE.addMusicAsync(music, false);
            this.host.showToast(Component.translatable("tmusic.modern.toast.added", music.getMeta().title()).getString());
        } else if (item instanceof Playlist playlist) {
            MusicPlayerHandler.INSTANCE.addMusicAsync(playlist::getList, false);
            this.host.showToast(Component.translatable("tmusic.modern.toast.added", playlist.getMeta().title()).getString());
        }
    }

    private void inspectItem(WithMetaData item) {
        if (item instanceof Music music) {
            this.host.openTrackInfo(music);
        } else if (item instanceof Playlist playlist) {
            this.openPlaylistInline(playlist);
        }
    }

    @FunctionalInterface
    private interface IconPainter {
        void paint(UiGraphics ui, int cx, int cy, int color);
    }

    private void rowIcon(UiGraphics ui, UiRect r, int mx, int my, int hoverCol, IconPainter painter, Runnable onClick) {
        boolean hov = r.contains(mx, my);
        if (hov) ui.fill(r, UiTheme.SURFACE_ACTIVE);
        painter.paint(ui, r.centerX(), r.centerY(), hov ? hoverCol : UiTheme.TEXT_MUTED);
        this.clicks.add(Pair.of(r, onClick));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.scrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (int i = this.clicks.size() - 1; i >= 0; i--) {
            if (this.clicks.get(i).getFirst().contains(mouseX, mouseY)) {
                this.clicks.get(i).getSecond().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return this.scrollbar.mouseDragged(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return this.scrollbar.mouseReleased(button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalDelta) {
        return this.scrollbar.mouseScrolled(mouseX, mouseY, verticalDelta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_ESCAPE && this.previewPlaylist != null) {
            this.previewPlaylist = null;
            this.scrollbar.reset();
            return true;
        }
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                && this.previewPlaylist == null
                && this.source != OnlineSource.LOCAL
                && this.subMode == SubMode.SEARCH
                && this.searchBox != null && this.searchBox.isFocused()) {
            this.page = 0;
            this.triggerSearch();
            return true;
        }
        return false;
    }
}
