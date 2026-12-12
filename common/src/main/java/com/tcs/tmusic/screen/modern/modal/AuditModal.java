package com.tcs.tmusic.screen.modern.modal;

import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.music.Music;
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
import java.util.List;

/** Modal listing player-submitted tracks awaiting moderator approval. */
public class AuditModal implements WorkspacePane {

    private static final int ROW_H = 30;

    public record Entry(String id, String submitter, Music music) {}

    private final WorkspaceHost host;
    private final boolean canAudit;
    private final List<Entry> entries;
    private final Runnable onChanged;
    private final List<Pair<UiRect, Runnable>> clicks = new ArrayList<>();
    private final UiScrollbar scrollbar = new UiScrollbar();
    private UiRect viewport = new UiRect(0, 0, 0, 0);
    private UiRect modalRect = new UiRect(0, 0, 0, 0);

    public AuditModal(WorkspaceHost host, boolean canAudit, List<Entry> entries, Runnable onChanged) {
        this.host = host;
        this.canAudit = canAudit;
        this.entries = new ArrayList<>(entries);
        this.onChanged = onChanged;
    }

    @Override
    public void render(UiGraphics ui, UiRect screenBounds, int mouseX, int mouseY, float delta) {
        this.clicks.clear();
        ui.fill(screenBounds, UiTheme.MODAL_DIM);

        int mw = Math.min(420, screenBounds.w() - 32);
        int mh = Math.min(360, screenBounds.h() - 40);
        this.modalRect = new UiRect(screenBounds.centerX() - mw / 2, screenBounds.centerY() - mh / 2, mw, mh);
        ui.fillSurface(this.modalRect, UiTheme.SURFACE_MODAL, UiTheme.BORDER_HOVER);

        UiRect inner = this.modalRect.inset(UiTheme.SPACE_MD);
        UiRect head = new UiRect(inner.x(), inner.y(), inner.w(), 16);
        String title = Component.translatable("tmusic.share.audit.title", entries.size()).getString();
        ui.drawEllipsizedText(title, head.x(), ui.textCenterY(head), head.w() - 22, UiTheme.TEXT_PRIMARY, true);
        UiRect closeBtn = new UiRect(head.right() - 16, head.y(), 16, 16);
        boolean closeHov = closeBtn.contains(mouseX, mouseY);
        if (closeHov) ui.fill(closeBtn, UiTheme.SURFACE_HOVER);
        UiIcons.drawClose(ui, closeBtn.centerX(), closeBtn.centerY(), closeHov ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_MUTED);
        this.clicks.add(Pair.of(closeBtn, this.host::closeModal));

        int top = head.bottom() + 6;
        this.viewport = new UiRect(inner.x(), top, inner.w(), Math.max(20, inner.bottom() - top));
        this.scrollbar.updateBounds(this.viewport, entries.size() * ROW_H);

        if (entries.isEmpty()) {
            ui.drawCenteredEllipsizedText(Component.translatable("tmusic.share.audit.empty").getString(),
                    this.viewport, UiTheme.TEXT_MUTED, false);
        } else {
            int scrollPx = this.scrollbar.scrollInt();
            for (int i = 0; i < entries.size(); i++) {
                int y = this.viewport.y() + i * ROW_H - scrollPx;
                if (y + ROW_H < this.viewport.y() || y > this.viewport.bottom()) continue;
                UiRect row = new UiRect(this.viewport.x(), y, this.viewport.w() - 10, ROW_H);
                boolean hov = row.contains(mouseX, mouseY);
                if (hov) ui.fill(row, UiTheme.SURFACE_HOVER);
                ui.fill(row.x(), row.bottom() - 1, row.right(), row.bottom(), UiTheme.ROW_DIVIDER);
                Entry e = entries.get(i);
                String t = e.music().getMeta() != null ? e.music().getMeta().title() : "?";
                String author = e.music().getMeta() != null ? e.music().getMeta().author() : "";
                ui.drawEllipsizedText(e.submitter() + ": " + t + " - " + author,
                        row.x() + 5, row.y() + 3, row.w() - 92, UiTheme.TEXT_PRIMARY, false);
                UiRect yes = new UiRect(row.right() - 84, row.y() + 5, 36, 18);
                UiRect no = new UiRect(row.right() - 42, row.y() + 5, 36, 18);
                ui.drawButton(yes, Component.translatable("tmusic.accept").getString(),
                        yes.contains(mouseX, mouseY), true, true);
                ui.drawButton(no, Component.translatable("tmusic.reject").getString(),
                        no.contains(mouseX, mouseY), true, true);
                final String entryId = e.id();
                this.clicks.add(Pair.of(yes, () -> act(true, entryId)));
                this.clicks.add(Pair.of(no, () -> act(false, entryId)));
            }
        }
        this.scrollbar.render(ui, mouseX, mouseY);
    }

    private void act(boolean approve, String entryId) {
        if (!canAudit) {
            this.host.showToast(Component.translatable("tmusic.share.no_permission").getString());
            return;
        }
        ServerMusicAgentManager.clientAudit(approve, entryId);
        this.entries.removeIf(e -> e.id().equals(entryId));
        this.onChanged.run();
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
        // Click outside closes.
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
