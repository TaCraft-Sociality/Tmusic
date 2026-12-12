package com.tcs.tmusic.screen.modern.modal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.util.Pair;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;
import com.tcs.tmusic.screen.modern.compat.UiGraphics;
import com.tcs.tmusic.screen.modern.ui.UiIcons;
import com.tcs.tmusic.screen.modern.ui.UiRect;
import com.tcs.tmusic.screen.modern.ui.UiScrollbar;
import com.tcs.tmusic.screen.modern.ui.UiTheme;
import com.tcs.tmusic.screen.modern.ui.WorkspaceHost;
import com.tcs.tmusic.screen.modern.ui.WorkspacePane;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Modal for moderators to ban/unban players from requesting songs and voting. */
public class BanModal implements WorkspacePane {

    private static final int ROW_H = 26;

    private final WorkspaceHost host;
    private final boolean canManage;
    private final Set<String> banned;
    private final List<Pair<UiRect, Runnable>> clicks = new ArrayList<>();
    private final UiScrollbar scrollbar = new UiScrollbar();
    private UiRect viewport = new UiRect(0, 0, 0, 0);
    private UiRect modalRect = new UiRect(0, 0, 0, 0);
    private UiRect searchRect = new UiRect(0, 0, 0, 0);
    private EditBox searchBox;

    public BanModal(WorkspaceHost host, boolean canManage, List<String> banned) {
        this.host = host;
        this.canManage = canManage;
        this.banned = new HashSet<>(banned);
    }

    @Override
    public void onActivate(WorkspaceHost host) {
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 160, 12,
                Component.translatable("tmusic.ban.search"));
        this.searchBox.setMaxLength(64);
        host.registerEditBox(this.searchBox);
        host.focusEditBox(this.searchBox);
    }

    @Override
    public void onDeactivate(WorkspaceHost host) {
        if (this.searchBox != null) {
            host.removeEditBox(this.searchBox);
            this.searchBox = null;
        }
    }

    /** Online player names except self, sorted. */
    private static List<String> onlineNames() {
        List<String> out = new ArrayList<>();
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (conn == null) return out;
        String self = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getName().getString() : "";
        for (PlayerInfo info : conn.getListedOnlinePlayers()) {
            String name = info.getProfile().name();
            if (name != null && !name.isEmpty() && !name.equals(self)) out.add(name);
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    @Override
    public void render(UiGraphics ui, UiRect screenBounds, int mouseX, int mouseY, float delta) {
        this.clicks.clear();
        ui.fill(screenBounds, UiTheme.MODAL_DIM);

        int mw = Math.min(380, screenBounds.w() - 32);
        int mh = Math.min(360, screenBounds.h() - 40);
        this.modalRect = new UiRect(screenBounds.centerX() - mw / 2, screenBounds.centerY() - mh / 2, mw, mh);
        ui.fillSurface(this.modalRect, UiTheme.SURFACE_MODAL, UiTheme.BORDER_HOVER);

        UiRect inner = this.modalRect.inset(UiTheme.SPACE_MD);
        UiRect head = new UiRect(inner.x(), inner.y(), inner.w(), 16);
        ui.drawEllipsizedText(Component.translatable("tmusic.ban.title").getString(),
                head.x(), ui.textCenterY(head), head.w() - 22, UiTheme.TEXT_PRIMARY, true);
        UiRect closeBtn = new UiRect(head.right() - 16, head.y(), 16, 16);
        boolean closeHov = closeBtn.contains(mouseX, mouseY);
        if (closeHov) ui.fill(closeBtn, UiTheme.SURFACE_HOVER);
        UiIcons.drawClose(ui, closeBtn.centerX(), closeBtn.centerY(), closeHov ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_MUTED);
        this.clicks.add(Pair.of(closeBtn, this.host::closeModal));

        int y = head.bottom() + 6;
        // Search input + apply button (ban/unban an arbitrary player id).
        this.searchRect = new UiRect(inner.x(), y, inner.w() - 118, UiTheme.CONTROL_HEIGHT);
        ui.drawInputBox(this.searchRect, this.searchBox, Component.translatable("tmusic.ban.search").getString());
        UiRect applyBan = new UiRect(this.searchRect.right() + 4, y, 54, UiTheme.CONTROL_HEIGHT);
        UiRect applyUnban = new UiRect(applyBan.right() + 4, y, 54, UiTheme.CONTROL_HEIGHT);
        ui.drawButton(applyBan, Component.translatable("tmusic.ban.ban").getString(),
                applyBan.contains(mouseX, mouseY), false, true);
        ui.drawButton(applyUnban, Component.translatable("tmusic.ban.unban").getString(),
                applyUnban.contains(mouseX, mouseY), false, true);
        this.clicks.add(Pair.of(applyBan, () -> applySearch(true)));
        this.clicks.add(Pair.of(applyUnban, () -> applySearch(false)));
        y += UiTheme.CONTROL_HEIGHT + 6;

        // Build list: search match first (if typed), then online players, then banned.
        List<String> players = new ArrayList<>();
        String query = this.searchBox != null ? this.searchBox.getValue().trim() : "";
        if (!query.isEmpty() && !players.contains(query)) players.add(query);
        for (String name : onlineNames()) if (!players.contains(name)) players.add(name);
        for (String name : banned) if (!players.contains(name)) players.add(name);
        if (!query.isEmpty()) {
            String lower = query.toLowerCase(Locale.ROOT);
            players.removeIf(n -> !n.toLowerCase(Locale.ROOT).contains(lower));
        }

        this.viewport = new UiRect(inner.x(), y, inner.w(), Math.max(20, inner.bottom() - y));
        this.scrollbar.updateBounds(this.viewport, players.size() * ROW_H);
        if (players.isEmpty()) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.ban.empty").getString(),
                    this.viewport, UiTheme.TEXT_MUTED, false);
        } else {
            int scrollPx = this.scrollbar.scrollInt();
            for (int i = 0; i < players.size(); i++) {
                int ry = this.viewport.y() + i * ROW_H - scrollPx;
                if (ry + ROW_H < this.viewport.y() || ry > this.viewport.bottom()) continue;
                UiRect rect = new UiRect(this.viewport.x(), ry, this.viewport.w() - 10, ROW_H);
                boolean hov = rect.contains(mouseX, mouseY);
                if (hov) ui.fill(rect, UiTheme.SURFACE_HOVER);
                ui.fill(rect.x(), rect.bottom() - 1, rect.right(), rect.bottom(), UiTheme.ROW_DIVIDER);
                String name = players.get(i);
                boolean isBanned = banned.contains(name);
                ui.drawEllipsizedText(name, rect.x() + 5, ui.textCenterY(rect),
                        rect.w() - 84, isBanned ? UiTheme.ACCENT_RED : UiTheme.TEXT_PRIMARY, false);
                UiRect btn = new UiRect(rect.right() - 76, rect.y() + 4, 72, 18);
                ui.drawButton(btn,
                        Component.translatable(isBanned ? "tmusic.ban.unban" : "tmusic.ban.ban").getString(),
                        btn.contains(mouseX, mouseY), false, true);
                final String target = name;
                final boolean unban = isBanned;
                this.clicks.add(Pair.of(btn, () -> act(target, unban)));
            }
        }
        this.scrollbar.render(ui, mouseX, mouseY);
    }

    private void applySearch(boolean ban) {
        String name = this.searchBox != null ? this.searchBox.getValue().trim() : "";
        if (name.isEmpty()) return;
        act(name, !ban);
    }

    private void act(String player, boolean unban) {
        if (!canManage) {
            this.host.showToast(Component.translatable("tmusic.share.no_permission").getString());
            return;
        }
        ServerMusicAgentManager.clientBan(player, !unban);
        if (unban) banned.remove(player); else banned.add(player);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.searchBox != null && this.searchRect.contains(mouseX, mouseY)) {
            this.host.focusEditBox(this.searchBox);
            return true;
        }
        if (this.scrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        for (Pair<UiRect, Runnable> click : this.clicks) {
            if (click.getFirst().contains(mouseX, mouseY)) {
                click.getSecond().run();
                return true;
            }
        }
        if (!this.modalRect.contains(mouseX, mouseY)) this.host.closeModal();
        return true;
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
