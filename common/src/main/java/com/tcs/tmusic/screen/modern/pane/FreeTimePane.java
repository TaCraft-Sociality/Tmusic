package com.tcs.tmusic.screen.modern.pane;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.util.Pair;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.screen.modern.compat.UiGraphics;
import com.tcs.tmusic.screen.modern.modal.AuditModal;
import com.tcs.tmusic.screen.modern.ui.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-wide shared playlist browser. The "shared" view shows only tracks
 * approved by moderators; the "other" view browses imported (Netease) groups.
 */
public class FreeTimePane implements WorkspacePane {

    private static final int SONG_ROW_H = 16;
    private static final int BTN_W = 46;
    private static final int PAGE_SIZE = 20;

    private final WorkspaceHost host;
    private final List<Pair<UiRect, Runnable>> clicks = new ArrayList<>();
    private final List<Group> groups = new ArrayList<>();
    private final List<GroupMeta> groupsMeta = new ArrayList<>();
    private final List<AuditModal.Entry> pending = new ArrayList<>();
    private final UiScrollbar scrollbar = new UiScrollbar();

    private UiRect viewport = new UiRect(0, 0, 0, 0);
    private int page = 0;
    private int totalSongs = 0;
    private boolean canAudit = false;
    private String scope = "shared";

    private enum View { SHARED, OTHER }
    private View view = View.SHARED;
    /** Selected group id inside OTHER view (null = group list). */
    private String selectedGroupId = null;

    private static class Group {
        final String name;
        final List<Music> tracks = new ArrayList<>();
        Group(String name) { this.name = name; }
    }

    private static class GroupMeta {
        final String id, name;
        final int count;
        final boolean shared;
        GroupMeta(String id, String name, int count, boolean shared) {
            this.id = id; this.name = name; this.count = count; this.shared = shared;
        }
    }

    public FreeTimePane(WorkspaceHost host) {
        this.host = host;
    }

    @Override
    public void onActivate(WorkspaceHost host) {
        com.tcs.tmusic.network.ClientMusicNetworkHandler.setFreeTimeRefreshListener(v -> loadPage());
        loadPage();
    }

    @Override
    public void onDeactivate(WorkspaceHost host) {
        com.tcs.tmusic.network.ClientMusicNetworkHandler.setFreeTimeRefreshListener(null);
    }

    private void loadPage() {
        com.tcs.tmusic.network.ClientMusicNetworkHandler.requestFreeTimePage(page, PAGE_SIZE, scope, this::applyPage);
    }

    private void applyPage(JsonObject data) {
        groups.clear();
        groupsMeta.clear();
        pending.clear();
        if (data == null) return;
        totalSongs = data.has("total") ? data.get("total").getAsInt() : 0;
        canAudit = data.has("canAudit") && data.get("canAudit").getAsBoolean();

        if (data.has("pending") && data.get("pending").isJsonArray()) {
            for (JsonElement pe : data.getAsJsonArray("pending")) {
                if (!pe.isJsonObject()) continue;
                JsonObject po = pe.getAsJsonObject();
                String id = po.has("id") ? po.get("id").getAsString() : "";
                String submitter = po.has("submitter") ? po.get("submitter").getAsString() : "?";
                Music music = po.has("music") && po.get("music").isJsonObject()
                        ? MusicJsonParsers.from(po.getAsJsonObject("music"), true) : null;
                if (music != null) pending.add(new AuditModal.Entry(id, submitter, music));
            }
        }

        if (data.has("groupsMeta") && data.get("groupsMeta").isJsonArray()) {
            for (JsonElement me : data.getAsJsonArray("groupsMeta")) {
                if (!me.isJsonObject()) continue;
                JsonObject mo = me.getAsJsonObject();
                groupsMeta.add(new GroupMeta(
                        mo.has("id") ? mo.get("id").getAsString() : "",
                        mo.has("name") ? mo.get("name").getAsString() : "Untitled",
                        mo.has("count") ? mo.get("count").getAsInt() : 0,
                        mo.has("shared") && mo.get("shared").getAsBoolean()));
            }
        }

        if (data.has("groups") && data.get("groups").isJsonArray()) {
            for (JsonElement element : data.getAsJsonArray("groups")) {
                if (!element.isJsonObject()) continue;
                JsonObject obj = element.getAsJsonObject();
                Group group = new Group(obj.has("name") ? obj.get("name").getAsString() : "Untitled");
                if (obj.has("tracks") && obj.get("tracks").isJsonArray()) {
                    for (JsonElement t : obj.getAsJsonArray("tracks")) {
                        if (!t.isJsonObject()) continue;
                        Music music = MusicJsonParsers.from(t.getAsJsonObject(), true);
                        if (music != null) group.tracks.add(music);
                    }
                }
                groups.add(group);
            }
        }
        clampPage();
        this.scrollbar.reset();
    }

    private int totalPages() { return Math.max(1, (int) Math.ceil((double) totalSongs / PAGE_SIZE)); }

    private void clampPage() {
        if (page < 0) page = 0;
        if (page >= totalPages()) page = totalPages() - 1;
    }

    /** True when the current screen shows a paginated song list (not the group list). */
    private boolean showingSongs() {
        return view == View.SHARED || (view == View.OTHER && selectedGroupId != null);
    }

    private void switchView(View v) {
        this.view = v;
        this.page = 0;
        this.selectedGroupId = null;
        this.scope = (v == View.SHARED) ? "shared" : "other";
        this.scrollbar.reset();
        loadPage();
    }

    private void playTrack(Music music) {
        if (MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT) {
            ServerMusicAgentManager.clientAddMusic(music);
        } else {
            com.tcs.tmusic.core.player.MusicPlayerHandler.INSTANCE.addMusicHereAsync(music, true, () -> {});
        }
        this.host.showToast(Component.translatable("tmusic.modern.toast.playing",
                music.getMeta() != null ? music.getMeta().title() : "").getString());
    }

    @Override
    public void render(UiGraphics ui, UiRect bounds, int mouseX, int mouseY, float delta) {
        this.clicks.clear();
        UiRect inner = bounds.inset(0, UiTheme.SPACE_MD);
        int y = inner.y();

        // Row 1: tabs (title row removed to save vertical space) + actions + back.
        int tabW = 76;
        UiRect sharedTab = new UiRect(inner.x(), y, tabW, UiTheme.CONTROL_HEIGHT);
        UiRect otherTab = new UiRect(inner.x() + tabW + 4, y, tabW, UiTheme.CONTROL_HEIGHT);
        ui.drawButton(sharedTab, Component.translatable("tmusic.share.tab.shared").getString(),
                sharedTab.contains(mouseX, mouseY), view == View.SHARED, true);
        ui.drawButton(otherTab, Component.translatable("tmusic.share.tab.other").getString(),
                otherTab.contains(mouseX, mouseY), view == View.OTHER, true);
        this.clicks.add(Pair.of(sharedTab, () -> switchView(View.SHARED)));
        this.clicks.add(Pair.of(otherTab, () -> switchView(View.OTHER)));

        int actionX = inner.right();
        if (view == View.SHARED && canAudit) {
            UiRect auditBtn = new UiRect(actionX - 74, y, 70, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(auditBtn, Component.translatable("tmusic.share.audit.btn").getString(),
                    auditBtn.contains(mouseX, mouseY), false, true);
            this.clicks.add(Pair.of(auditBtn, this::openAudit));
        }
        // Back button on the top row, never overlapping the song list.
        if (view == View.OTHER && selectedGroupId != null) {
            UiRect backBtn = new UiRect(actionX - 74, y, 70, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(backBtn, Component.translatable("tmusic.modern.back").getString(),
                    backBtn.contains(mouseX, mouseY), false, true);
            this.clicks.add(Pair.of(backBtn, () -> {
                selectedGroupId = null; scope = "other"; page = 0; scrollbar.reset(); loadPage();
            }));
        }
        y += UiTheme.CONTROL_HEIGHT + 4;

        // Row 2: pagination only when showing a song list.
        if (showingSongs()) {
            UiRect nextBtn = new UiRect(inner.right() - BTN_W, y, BTN_W, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(nextBtn, Component.translatable("tmusic.modern.freetime.next").getString(),
                    nextBtn.contains(mouseX, mouseY), page < totalPages() - 1, true);
            if (page < totalPages() - 1) {
                this.clicks.add(Pair.of(nextBtn, () -> { page++; loadPage(); }));
            }
            UiRect pageLblRect = new UiRect(nextBtn.x() - 62, y, 58, UiTheme.CONTROL_HEIGHT);
            ui.drawCenteredEllipsizedText((page + 1) + " / " + totalPages(), pageLblRect, UiTheme.TEXT_SECONDARY, false);
            UiRect prevBtn = new UiRect(pageLblRect.x() - BTN_W - 4, y, BTN_W, UiTheme.CONTROL_HEIGHT);
            ui.drawButton(prevBtn, Component.translatable("tmusic.modern.freetime.prev").getString(),
                    prevBtn.contains(mouseX, mouseY), page > 0, true);
            if (page > 0) {
                this.clicks.add(Pair.of(prevBtn, () -> { page--; loadPage(); }));
            }
            // Group name on the left of the pagination row.
            String groupName = groups.isEmpty() ? "" : "▶ " + groups.get(0).name;
            int nameW = Math.max(40, prevBtn.x() - inner.x() - 8);
            ui.drawEllipsizedText(groupName, inner.x() + 2,
                    ui.textCenterY(new UiRect(0, y, 0, UiTheme.CONTROL_HEIGHT)),
                    nameW, UiTheme.ACCENT_GREEN, true);
            y += UiTheme.CONTROL_HEIGHT + 4;
        }

        ui.fill(inner.x(), y - 2, inner.right(), y - 1, UiTheme.HAIRLINE);
        this.viewport = new UiRect(inner.x(), y, inner.w() - 10, Math.max(20, inner.bottom() - y));

        if (showingSongs()) {
            renderSongs(ui, mouseX, mouseY);
        } else {
            renderGroupList(ui, mouseX, mouseY);
        }
        this.scrollbar.render(ui, mouseX, mouseY);
    }

    private void openAudit() {
        this.host.openAuditModal(canAudit, pending, this::loadPage);
    }

    /** Render the current page's songs as single-line rows: "N. title - author". */
    private void renderSongs(UiGraphics ui, int mouseX, int mouseY) {
        int contentH = 0;
        for (Group g : groups) contentH += g.tracks.size() * SONG_ROW_H;
        this.scrollbar.updateBounds(this.viewport, contentH);

        int scrollPx = this.scrollbar.scrollInt();
        int ry = this.viewport.y() - scrollPx;
        int base = page * PAGE_SIZE;
        int songNo = base;
        for (Group g : groups) {
            for (Music track : g.tracks) {
                songNo++;
                if (ry + SONG_ROW_H >= this.viewport.y() && ry <= this.viewport.bottom()) {
                    UiRect rect = new UiRect(this.viewport.x(), ry, this.viewport.w(), SONG_ROW_H);
                    boolean hov = rect.contains(mouseX, mouseY);
                    if (hov) ui.fill(rect, UiTheme.SURFACE_HOVER);
                    ui.fill(rect.x(), rect.bottom() - 1, rect.right(), rect.bottom(), UiTheme.ROW_DIVIDER);
                    String t = track.getMeta() != null ? track.getMeta().title() : "?";
                    String author = track.getMeta() != null ? track.getMeta().author() : "";
                    String line = songNo + ". " + t + (author.isEmpty() ? "" : " - " + author);
                    boolean canRemove = view == View.SHARED && canAudit;
                    int textRight = rect.w() - (canRemove ? 88 : 48);
                    ui.drawEllipsizedText(line, rect.x() + 6, ui.textCenterY(rect),
                            textRight, hov ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY, false);
                    // Text play button on the right.
                    UiRect playBtn = new UiRect(rect.right() - (canRemove ? 88 : 44), rect.y() + 1, 40, SONG_ROW_H - 2);
                    ui.drawButton(playBtn, "播放", playBtn.contains(mouseX, mouseY), true, true);
                    this.clicks.add(Pair.of(playBtn, () -> playTrack(track)));
                    // Moderator-only remove button (shared playlist index).
                    if (canRemove) {
                        final int removeIndex = songNo - 1;
                        UiRect delBtn = new UiRect(rect.right() - 44, rect.y() + 1, 40, SONG_ROW_H - 2);
                        ui.drawButton(delBtn, "删除", delBtn.contains(mouseX, mouseY), false, true);
                        this.clicks.add(Pair.of(delBtn, () -> {
                            ServerMusicAgentManager.clientRemoveShared(removeIndex);
                            loadPage();
                        }));
                    }
                }
                ry += SONG_ROW_H;
            }
        }
        if (groups.isEmpty()) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.modern.freetime.empty").getString(),
                    this.viewport, UiTheme.TEXT_MUTED, false);
        }
    }

    /** OTHER view group list (no pagination here). */
    private void renderGroupList(UiGraphics ui, int mouseX, int mouseY) {
        List<GroupMeta> other = new ArrayList<>();
        for (GroupMeta m : groupsMeta) if (!m.shared) other.add(m);
        int rowH = SONG_ROW_H + 6;
        this.scrollbar.updateBounds(this.viewport, other.size() * rowH);
        int scrollPx = this.scrollbar.scrollInt();
        if (other.isEmpty()) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.modern.freetime.empty").getString(),
                    this.viewport, UiTheme.TEXT_MUTED, false);
            return;
        }
        for (int i = 0; i < other.size(); i++) {
            int y = this.viewport.y() + i * rowH - scrollPx;
            if (y + rowH < this.viewport.y() || y > this.viewport.bottom()) continue;
            UiRect rect = new UiRect(this.viewport.x(), y, this.viewport.w() - 10, rowH);
            boolean hov = rect.contains(mouseX, mouseY);
            if (hov) ui.fill(rect, UiTheme.SURFACE_HOVER);
            ui.fill(rect.x(), rect.bottom() - 1, rect.right(), rect.bottom(), UiTheme.ROW_DIVIDER);
            GroupMeta m = other.get(i);
            ui.drawEllipsizedText("▶ " + m.name + " (" + m.count + ")",
                    rect.x() + 6, ui.textCenterY(rect), rect.w() - 12, UiTheme.TEXT_PRIMARY, false);
            final String id = m.id;
            this.clicks.add(Pair.of(rect, () -> {
                selectedGroupId = id; scope = id; page = 0; scrollbar.reset(); loadPage();
            }));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.scrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        for (Pair<UiRect, Runnable> click : this.clicks) {
            if (click.getFirst().contains(mouseX, mouseY)) {
                click.getSecond().run();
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
}
