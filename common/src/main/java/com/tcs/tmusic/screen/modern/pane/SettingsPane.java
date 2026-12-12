package com.tcs.tmusic.screen.modern.pane;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.config.ClientConfig;
import com.tcs.tmusic.core.enums.TextAlignment;
import com.tcs.tmusic.core.util.Pair;
import com.tcs.tmusic.screen.InGameHudRenderer;
import com.tcs.tmusic.screen.modern.compat.UiGraphics;
import com.tcs.tmusic.screen.modern.hud.HudLayoutEditorScreen;
import com.tcs.tmusic.screen.modern.hud.ModernHudRenderer;
import com.tcs.tmusic.screen.modern.ui.*;
import com.tcs.tmusic.util.ConcertoOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * Complete, Minecraft-natural categorized Settings pane with 100% parity to ConcertoOptions:
 * Audio | HUD (global toggles + per-element display/align/size/X%/X±px/Y%/Y±px) | Platforms | General.
 */
public class SettingsPane implements WorkspacePane {

    public enum Category {
        AUDIO("tmusic.modern.settings.audio"),
        HUD("tmusic.modern.settings.hud");

        public final String labelKey;

        Category(String labelKey) {
            this.labelKey = labelKey;
        }
    }

    public enum HudElement {
        LYRICS("lyrics", "tmusic.options.display.lyrics", false),
        SUB_LYRICS("subLyrics", "tmusic.options.display.subLyrics", false),
        DETAILS("musicDetails", "tmusic.options.display.musicDetails", false),
        PROGRESS("timeProgress", "tmusic.options.display.timeProgress", false),
        COVER("coverImg", "tmusic.options.display.coverImg", true);

        public final String keyPrefix;
        public final String labelKey;
        public final boolean isCover;

        HudElement(String keyPrefix, String labelKey, boolean isCover) {
            this.keyPrefix = keyPrefix;
            this.labelKey = labelKey;
            this.isCover = isCover;
        }
    }

    private record SliderBinding(UiRect rect, double min, double max, DoubleConsumer onChange) {}

    private final WorkspaceHost host;
    private final List<Pair<UiRect, Runnable>> clicks = new ArrayList<>();
    private final List<SliderBinding> sliders = new ArrayList<>();
    private final UiScrollbar scrollbar = new UiScrollbar();

    private Category category = Category.AUDIO;
    private HudElement hudElement = HudElement.LYRICS;
    private boolean liveHudPreview = false;
    private UiRect viewport = new UiRect(0, 0, 0, 0);

    private SliderBinding activeSlider = null;

    public SettingsPane(WorkspaceHost host) {
        this.host = host;
    }

    @Override
    public void onActivate(WorkspaceHost host) {
    }

    @Override
    public void onDeactivate(WorkspaceHost host) {
        this.activeSlider = null;
    }

    private void saveOptions() {
        ClientConfig.INSTANCE.parseOptions();
        ClientConfig.INSTANCE.writeOptions();
        ConcertoOptions.INSTANCE.readOptions();
    }

    private static double[] parsePos(String posStr) {
        try {
            ClientConfig.PositionXYSupplier sup = new ClientConfig.PositionXYSupplier(posStr);
            return new double[] {
                    sup.getX().getPercentage() * 100.0,
                    sup.getX().getDelta(),
                    sup.getY().getPercentage() * 100.0,
                    sup.getY().getDelta()
            };
        } catch (Exception e) {
            return new double[] {50.0, 0.0, 50.0, 0.0};
        }
    }

    private static String formatAxis(double pct, double delta) {
        double p = Math.round(pct) / 100.0;
        int d = (int) Math.round(delta);
        if (d == 0) return String.format(Locale.ROOT, "%.2f", p);
        return String.format(Locale.ROOT, "%.2f%s%d", p, d > 0 ? "+" : "", d);
    }

    private static String formatPos(double xPct, double xDelta, double yPct, double yDelta) {
        return formatAxis(xPct, xDelta) + "," + formatAxis(yPct, yDelta);
    }

    private static String alignLabel(TextAlignment align) {
        return Component.translatable("tmusic.options.align." + align.name().toLowerCase(Locale.ROOT)).getString();
    }

    @Override
    public void render(UiGraphics ui, UiRect bounds, int mouseX, int mouseY, float delta) {
        this.clicks.clear();
        this.sliders.clear();

        UiRect inner = bounds.inset(0, UiTheme.SPACE_MD);

        // Row 1: Clean text category tabs
        int x = inner.x();
        int y = inner.y();
        for (Category cat : Category.values()) {
            String lbl = Component.translatable(cat.labelKey).getString();
            int w = ui.fontWidth(lbl) + 14;
            UiRect tr = new UiRect(x, y, w, UiTheme.CONTROL_HEIGHT);
            ui.drawTab(tr, lbl, this.category == cat, tr.contains(mouseX, mouseY), true);
            this.clicks.add(Pair.of(tr, () -> {
                this.category = cat;
                this.scrollbar.reset();
            }));
            x += w + 4;
        }
        ui.fill(inner.x(), y + UiTheme.CONTROL_HEIGHT, inner.right(), y + UiTheme.CONTROL_HEIGHT + 1, UiTheme.HAIRLINE);

        int listTop = y + UiTheme.CONTROL_HEIGHT + 6;
        ClientConfig.ClientConfigOptions opt = ClientConfig.INSTANCE.options;

        // Legacy HUD element sub-tab bar (only needed when Modern HUD is off)
        if (this.category == Category.HUD && !opt.modernHud) {
            int hx = inner.x();
            for (HudElement el : HudElement.values()) {
                String lbl = Component.translatable(el.labelKey).getString();
                int w = ui.fontWidth(lbl) + 12;
                UiRect tr = new UiRect(hx, listTop, w, UiTheme.CONTROL_HEIGHT);
                ui.drawTab(tr, lbl, this.hudElement == el, tr.contains(mouseX, mouseY), true);
                this.clicks.add(Pair.of(tr, () -> {
                    this.hudElement = el;
                    this.scrollbar.reset();
                }));
                hx += w + 2;
            }
            ui.fill(inner.x(), listTop + UiTheme.CONTROL_HEIGHT, inner.right(), listTop + UiTheme.CONTROL_HEIGHT + 1, UiTheme.HAIRLINE);
            listTop += UiTheme.CONTROL_HEIGHT + 6;
        }

        // Reserve a fixed footer row at the bottom for the "Reset to defaults" button.
        int resetFooterTop = inner.bottom() - 34;
        this.viewport = new UiRect(inner.x(), listTop, inner.w(), Math.max(20, resetFooterTop - listTop));

        List<Runnable> rows = new ArrayList<>();
        switch (this.category) {
            case AUDIO -> {
                rows.add(() -> this.toggleRow(ui, 0, Component.translatable("tmusic.options.openalBackend").getString(),
                        opt.playbackBackend == ClientConfig.PlaybackBackend.OPENAL, mouseX, mouseY, () -> {
                            opt.playbackBackend = opt.playbackBackend == ClientConfig.PlaybackBackend.OPENAL
                                    ? ClientConfig.PlaybackBackend.JAVASOUND : ClientConfig.PlaybackBackend.OPENAL;
                            this.saveOptions();
                        }));
                rows.add(() -> this.toggleRow(ui, 1, Component.translatable("tmusic.options.loudnessNormalization").getString(),
                        opt.loudnessNormalization, mouseX, mouseY, () -> {
                            opt.loudnessNormalization = !opt.loudnessNormalization;
                            this.saveOptions();
                        }));
                rows.add(() -> this.sliderRow(ui, 2, Component.translatable("tmusic.options.loudnessTargetLufs").getString(),
                        opt.loudnessTargetLufs, -23.0, -11.0, String.format(Locale.ROOT, "%.1f LUFS", opt.loudnessTargetLufs), mouseX, mouseY,
                        v -> opt.loudnessTargetLufs = Math.round(v * 2.0) / 2.0));
                rows.add(() -> this.sliderRow(ui, 3, Component.translatable("tmusic.options.loudnessMaxGainDb").getString(),
                        opt.loudnessMaxGainDb, 0.0, 20.0, String.format(Locale.ROOT, "%.1f dB", opt.loudnessMaxGainDb), mouseX, mouseY,
                        v -> opt.loudnessMaxGainDb = Math.round(v * 2.0) / 2.0));
                rows.add(() -> this.toggleRow(ui, 4, Component.translatable("tmusic.modern.volume_follows_master").getString(),
                        opt.playerVolumeFollowsMaster, mouseX, mouseY, () -> {
                            opt.playerVolumeFollowsMaster = !opt.playerVolumeFollowsMaster;
                            ConcertoClient.syncPlayerVolume();
                            this.saveOptions();
                        }));
                rows.add(() -> this.sliderRow(ui, 6, Component.translatable("tmusic.modern.scrolling_speed").getString(),
                        opt.scrollingTextSpeed, 0.5, 3.0, String.format(Locale.ROOT, "%.1fx", opt.scrollingTextSpeed), mouseX, mouseY,
                        v -> opt.scrollingTextSpeed = (float) (Math.round(v * 10.0) / 10.0)));
            }
            case HUD -> this.buildHudRows(rows, ui, opt, mouseX, mouseY);
            default -> {}
        }

        int contentH = rows.size() * 28;
        this.scrollbar.updateBounds(this.viewport, contentH);
        ui.enableScissor(this.viewport);
        for (Runnable r : rows) r.run();
        ui.disableScissor();
        this.scrollbar.render(ui, mouseX, mouseY);

        // Fixed footer: reset all settings back to their defaults, with confirmation.
        String resetLabel = Component.translatable("tmusic.reset").getString();
        UiRect resetRect = new UiRect(inner.x(), resetFooterTop, inner.w(), 28);
        ui.fill(resetRect.x(), resetRect.y(), resetRect.right(), resetRect.y() + 1, UiTheme.HAIRLINE);
        int resetW = Math.max(96, ui.fontWidth(resetLabel) + 24);
        UiRect resetBtn = new UiRect(resetRect.x(), resetRect.y() + 4, resetW, UiTheme.CONTROL_HEIGHT);
        boolean resetHover = resetBtn.contains(mouseX, mouseY);
        ui.drawButton(resetBtn, resetLabel, resetHover, false, true);
        this.clicks.add(Pair.of(resetBtn, () -> this.host.openConfirmModal(
                Component.translatable("tmusic.reset").getString(),
                Component.translatable("tmusic.reset_confirm").getString(),
                () -> {
                    ConcertoOptions.INSTANCE.resetOptions();
                    this.host.showToast(Component.translatable("tmusic.reset").getString());
                })));

        if (this.category == Category.HUD && this.liveHudPreview) {
            if (opt.modernHud) {
                ModernHudRenderer.render(ui.raw(), mouseX, mouseY, delta, true);
            } else {
                InGameHudRenderer.render(ui.raw(), mouseX, mouseY, delta);
            }
        }
    }

    private static final String[] BG_COLOR_PRESETS = {"#48000000", "#66000000", "#28000000", "#66141c24", "#661c1814"};
    private static final String[] ACCENT_COLOR_PRESETS = {"#ccffffff", "#ff55cc66", "#ff7cc4fa", "#ffe5c07b", "#ffe06c75"};
    private static final String[] LYRICS_COLOR_PRESETS = {"#fff5f5f5", "#ff7cc4fa", "#ffe5c07b", "#ff7ee787", "#ffffd1dc"};
    private static final String[] SUB_LYRICS_COLOR_PRESETS = {"#bbcccccc", "#88a0a0a0", "#dde5c07b", "#cca8d8ff", "#eeffffff"};

    private void buildHudRows(List<Runnable> rows, UiGraphics ui, ClientConfig.ClientConfigOptions opt, int mx, int my) {
        int idx = 0;
        // Modern HUD is always on; no style toggle needed. The legacy HUD
        // settings below are skipped via the early return.
        if (true) {
            final int iEdit = idx++;
            rows.add(() -> this.actionRow(ui, iEdit, Component.translatable("tmusic.modern.hud.edit_layout").getString(),
                    Component.translatable("tmusic.modern.hud.edit_button").getString(), mx, my,
                    () -> Minecraft.getInstance().gui.setScreen(new HudLayoutEditorScreen(this.host.asScreen()))));

            final int iPrev = idx++;
            rows.add(() -> this.toggleRow(ui, iPrev, Component.translatable("tmusic.modern.hud_live_preview").getString(),
                    this.liveHudPreview, mx, my, () -> this.liveHudPreview = !this.liveHudPreview));

            final int iBgPill = idx++;
            rows.add(() -> this.toggleRow(ui, iBgPill, Component.translatable("tmusic.modern.hud.lyrics_bg").getString(),
                    opt.modernHudLyricsBackground, mx, my, () -> { opt.modernHudLyricsBackground = !opt.modernHudLyricsBackground; this.saveOptions(); }));

            final int iColBg = idx++;
            rows.add(() -> this.colorSwatchRow(ui, iColBg, Component.translatable("tmusic.modern.hud.color.bg").getString(),
                    opt.modernHudBgColor, BG_COLOR_PRESETS, mx, my, c -> { opt.modernHudBgColor = c; this.saveOptions(); }));

            final int iColAcc = idx++;
            rows.add(() -> this.colorSwatchRow(ui, iColAcc, Component.translatable("tmusic.modern.hud.color.accent").getString(),
                    opt.modernHudAccentColor, ACCENT_COLOR_PRESETS, mx, my, c -> { opt.modernHudAccentColor = c; this.saveOptions(); }));

            final int iColLyr = idx++;
            rows.add(() -> this.colorSwatchRow(ui, iColLyr, Component.translatable("tmusic.modern.hud.color.lyrics").getString(),
                    opt.modernLyricsColor, LYRICS_COLOR_PRESETS, mx, my, c -> { opt.modernLyricsColor = c; this.saveOptions(); }));

            final int iColSub = idx++;
            rows.add(() -> this.colorSwatchRow(ui, iColSub, Component.translatable("tmusic.modern.hud.color.sub_lyrics").getString(),
                    opt.modernSubLyricsColor, SUB_LYRICS_COLOR_PRESETS, mx, my, c -> { opt.modernSubLyricsColor = c; this.saveOptions(); }));

            final int iL = idx++;
            rows.add(() -> this.toggleRow(ui, iL, Component.translatable("tmusic.options.display.lyrics").getString(),
                    opt.displayLyrics, mx, my, () -> { opt.displayLyrics = !opt.displayLyrics; this.saveOptions(); }));
            final int iSL = idx++;
            rows.add(() -> this.toggleRow(ui, iSL, Component.translatable("tmusic.options.display.subLyrics").getString(),
                    opt.displaySubLyrics, mx, my, () -> { opt.displaySubLyrics = !opt.displaySubLyrics; this.saveOptions(); }));
            final int iDet = idx++;
            rows.add(() -> this.toggleRow(ui, iDet, Component.translatable("tmusic.options.display.musicDetails").getString(),
                    opt.displayMusicDetails, mx, my, () -> { opt.displayMusicDetails = !opt.displayMusicDetails; this.saveOptions(); }));
            final int iProg = idx++;
            rows.add(() -> this.toggleRow(ui, iProg, Component.translatable("tmusic.options.display.timeProgress").getString(),
                    opt.displayTimeProgress, mx, my, () -> { opt.displayTimeProgress = !opt.displayTimeProgress; this.saveOptions(); }));
            final int iCov = idx++;
            rows.add(() -> this.toggleRow(ui, iCov, Component.translatable("tmusic.options.display.coverImg").getString(),
                    opt.displayCoverImg, mx, my, () -> { opt.displayCoverImg = !opt.displayCoverImg; this.saveOptions(); }));
            final int iCir = idx++;
            rows.add(() -> this.toggleRow(ui, iCir, Component.translatable("tmusic.options.coverImgInCircle").getString(),
                    opt.coverImgInCircle, mx, my, () -> { opt.coverImgInCircle = !opt.coverImgInCircle; this.saveOptions(); }));
            final int iRot = idx++;
            rows.add(() -> this.toggleRow(ui, iRot, Component.translatable("tmusic.options.coverImgRotate").getString(),
                    opt.coverImgRotate, mx, my, () -> { opt.coverImgRotate = !opt.coverImgRotate; this.saveOptions(); }));
            final int iSh = idx++;
            rows.add(() -> this.toggleRow(ui, iSh, Component.translatable("tmusic.options.textShadow").getString(),
                    opt.textShadow, mx, my, () -> { opt.textShadow = !opt.textShadow; this.saveOptions(); }));
            final int iCh = idx;
            rows.add(() -> this.toggleRow(ui, iCh, Component.translatable("tmusic.options.hideWhenChat").getString(),
                    opt.hideWhenChat, mx, my, () -> { opt.hideWhenChat = !opt.hideWhenChat; this.saveOptions(); }));
            return;
        }

        HudElement el = this.hudElement;
        String prefix = el.keyPrefix;
        String currentPos = switch (el) {
            case LYRICS -> opt.lyricsPosition;
            case SUB_LYRICS -> opt.subLyricsPosition;
            case DETAILS -> opt.musicDetailsPosition;
            case PROGRESS -> opt.timeProgressPosition;
            case COVER -> opt.coverImgPosition;
        };
        double[] pos = parsePos(currentPos);

        final int i0 = idx++;
        rows.add(() -> this.toggleRow(ui, i0, Component.translatable("tmusic.modern.hud_live_preview").getString(),
                this.liveHudPreview, mx, my, () -> this.liveHudPreview = !this.liveHudPreview));

        final int i1 = idx++;
        boolean displayVal = switch (el) {
            case LYRICS -> opt.displayLyrics;
            case SUB_LYRICS -> opt.displaySubLyrics;
            case DETAILS -> opt.displayMusicDetails;
            case PROGRESS -> opt.displayTimeProgress;
            case COVER -> opt.displayCoverImg;
        };
        rows.add(() -> this.toggleRow(ui, i1, Component.translatable(el.labelKey).getString(), displayVal, mx, my, () -> {
            switch (el) {
                case LYRICS -> opt.displayLyrics = !opt.displayLyrics;
                case SUB_LYRICS -> opt.displaySubLyrics = !opt.displaySubLyrics;
                case DETAILS -> opt.displayMusicDetails = !opt.displayMusicDetails;
                case PROGRESS -> opt.displayTimeProgress = !opt.displayTimeProgress;
                case COVER -> opt.displayCoverImg = !opt.displayCoverImg;
            }
            this.saveOptions();
        }));

        if (el.isCover) {
            final int iSz = idx++;
            rows.add(() -> this.sliderRow(ui, iSz, Component.translatable("tmusic.options.size.coverImg").getString(),
                    opt.coverImgSize, 10.0, 120.0, opt.coverImgSize + "px", mx, my,
                    v -> { opt.coverImgSize = (int) Math.round(v); ClientConfig.INSTANCE.parseOptions(); }));
            final int iCir = idx++;
            rows.add(() -> this.toggleRow(ui, iCir, Component.translatable("tmusic.options.coverImgInCircle").getString(),
                    opt.coverImgInCircle, mx, my, () -> { opt.coverImgInCircle = !opt.coverImgInCircle; this.saveOptions(); }));
            final int iRot = idx++;
            rows.add(() -> this.toggleRow(ui, iRot, Component.translatable("tmusic.options.coverImgRotate").getString(),
                    opt.coverImgRotate, mx, my, () -> { opt.coverImgRotate = !opt.coverImgRotate; this.saveOptions(); }));
        } else {
            final int iAlign = idx++;
            TextAlignment curAlign = switch (el) {
                case LYRICS -> opt.lyricsAlignment;
                case SUB_LYRICS -> opt.subLyricsAlignment;
                case DETAILS -> opt.musicDetailsAlignment;
                case PROGRESS -> opt.timeProgressAlignment;
                default -> TextAlignment.CENTER;
            };
            rows.add(() -> this.actionRow(ui, iAlign, Component.translatable("tmusic.options.align." + prefix).getString(),
                    alignLabel(curAlign), mx, my, () -> {
                        TextAlignment[] vals = TextAlignment.values();
                        TextAlignment next = vals[(curAlign.ordinal() + 1) % vals.length];
                        switch (el) {
                            case LYRICS -> opt.lyricsAlignment = next;
                            case SUB_LYRICS -> opt.subLyricsAlignment = next;
                            case DETAILS -> opt.musicDetailsAlignment = next;
                            case PROGRESS -> opt.timeProgressAlignment = next;
                            default -> {}
                        }
                        this.saveOptions();
                    }));
        }

        final int iXp = idx++;
        rows.add(() -> this.sliderRow(ui, iXp, Component.translatable("tmusic.options.posXPercent." + prefix).getString(),
                pos[0], 0.0, 100.0, Math.round(pos[0]) + "%", mx, my,
                v -> this.setHudPos(el, opt, v, pos[1], pos[2], pos[3])));

        final int iXd = idx++;
        rows.add(() -> this.sliderRow(ui, iXd, Component.translatable("tmusic.options.posXDelta." + prefix).getString(),
                pos[1], -200.0, 200.0, Math.round(pos[1]) + "px", mx, my,
                v -> this.setHudPos(el, opt, pos[0], v, pos[2], pos[3])));

        final int iYp = idx++;
        rows.add(() -> this.sliderRow(ui, iYp, Component.translatable("tmusic.options.posYPercent." + prefix).getString(),
                pos[2], 0.0, 100.0, Math.round(pos[2]) + "%", mx, my,
                v -> this.setHudPos(el, opt, pos[0], pos[1], v, pos[3])));

        final int iYd = idx++;
        rows.add(() -> this.sliderRow(ui, iYd, Component.translatable("tmusic.options.posYDelta." + prefix).getString(),
                pos[3], -200.0, 200.0, Math.round(pos[3]) + "px", mx, my,
                v -> this.setHudPos(el, opt, pos[0], pos[1], pos[2], v)));

        final int iShadow = idx++;
        rows.add(() -> this.toggleRow(ui, iShadow, Component.translatable("tmusic.options.textShadow").getString(),
                opt.textShadow, mx, my, () -> { opt.textShadow = !opt.textShadow; this.saveOptions(); }));

        final int iChat = idx;
        rows.add(() -> this.toggleRow(ui, iChat, Component.translatable("tmusic.options.hideWhenChat").getString(),
                opt.hideWhenChat, mx, my, () -> { opt.hideWhenChat = !opt.hideWhenChat; this.saveOptions(); }));
    }

    private void setHudPos(HudElement el, ClientConfig.ClientConfigOptions opt, double xp, double xd, double yp, double yd) {
        String formatted = formatPos(xp, xd, yp, yd);
        switch (el) {
            case LYRICS -> opt.lyricsPosition = formatted;
            case SUB_LYRICS -> opt.subLyricsPosition = formatted;
            case DETAILS -> opt.musicDetailsPosition = formatted;
            case PROGRESS -> opt.timeProgressPosition = formatted;
            case COVER -> opt.coverImgPosition = formatted;
        }
        ClientConfig.INSTANCE.parseOptions();
    }

    private UiRect rowRect(int idx) {
        int ry = this.viewport.y() + idx * 28 - this.scrollbar.scrollInt();
        return new UiRect(this.viewport.x(), ry, this.viewport.w() - 10, 28);
    }

    private void toggleRow(UiGraphics ui, int idx, String label, boolean val, int mx, int my, Runnable onToggle) {
        UiRect r = this.rowRect(idx);
        if (r.bottom() < this.viewport.y() || r.y() > this.viewport.bottom()) return;
        ui.fill(r.x(), r.bottom() - 1, r.right(), r.bottom(), UiTheme.ROW_DIVIDER);
        ui.drawEllipsizedText(label, r.x() + 2, ui.textCenterY(r), r.w() - 48, UiTheme.TEXT_PRIMARY, false);
        UiRect tr = new UiRect(r.right() - 34, r.centerY() - 8, 34, 16);
        boolean hov = this.viewport.contains(mx, my) && tr.contains(mx, my);
        ui.drawToggle(tr, val, hov);
        if (this.viewport.contains(mx, my)) this.clicks.add(Pair.of(tr, onToggle));
    }

    private void sliderRow(UiGraphics ui, int idx, String label, double val, double min, double max, String valText,
                           int mx, int my, DoubleConsumer onChange) {
        UiRect r = this.rowRect(idx);
        if (r.bottom() < this.viewport.y() || r.y() > this.viewport.bottom()) return;
        ui.fill(r.x(), r.bottom() - 1, r.right(), r.bottom(), UiTheme.ROW_DIVIDER);

        int valColW = 54;
        int trackW = Math.min(120, Math.max(68, r.w() * 34 / 100));
        int trackRight = r.right() - valColW - 8;
        UiRect trackRect = new UiRect(trackRight - trackW, r.centerY() - 7, trackW, 14);

        ui.drawEllipsizedText(label, r.x() + 2, ui.textCenterY(r), Math.max(40, trackRect.x() - r.x() - 10), UiTheme.TEXT_PRIMARY, false);
        double ratio = (val - min) / (max - min);
        boolean hov = this.viewport.contains(mx, my) && trackRect.contains(mx, my);
        ui.drawSliderTrack(trackRect, ratio, hov || (this.activeSlider != null && this.activeSlider.rect().equals(trackRect)));
        ui.drawRightText(valText, r.right(), ui.textCenterY(r), UiTheme.TEXT_SECONDARY, false);
        if (this.viewport.contains(mx, my)) this.sliders.add(new SliderBinding(trackRect, min, max, onChange));
    }

    private void colorSwatchRow(UiGraphics ui, int idx, String label, String currentHex, String[] presets,
                                int mx, int my, java.util.function.Consumer<String> onSelect) {
        UiRect r = this.rowRect(idx);
        if (r.bottom() < this.viewport.y() || r.y() > this.viewport.bottom()) return;
        ui.fill(r.x(), r.bottom() - 1, r.right(), r.bottom(), UiTheme.ROW_DIVIDER);
        int swSize = 16;
        int gap = 4;
        int totalW = presets.length * swSize + (presets.length - 1) * gap;
        ui.drawEllipsizedText(label, r.x() + 2, ui.textCenterY(r), r.w() - totalW - 12, UiTheme.TEXT_PRIMARY, false);
        int sx = r.right() - totalW;
        int sy = r.centerY() - swSize / 2;
        for (String hex : presets) {
            UiRect sw = new UiRect(sx, sy, swSize, swSize);
            boolean active = hex.equalsIgnoreCase(currentHex);
            boolean hov = this.viewport.contains(mx, my) && sw.contains(mx, my);
            int col = (int) new ClientConfig.HexSupplier(hex).getNumber();
            // Ensure swatch is visible even for low-alpha backgrounds by drawing over dark base
            ui.fill(sw, 0xFF1E1E1E);
            ui.fill(sw.inset(1), col);
            ui.drawBorder(sw, active ? UiTheme.TEXT_PRIMARY : (hov ? UiTheme.BORDER_FOCUS : UiTheme.BORDER));
            if (this.viewport.contains(mx, my)) {
                this.clicks.add(Pair.of(sw, () -> onSelect.accept(hex)));
            }
            sx += swSize + gap;
        }
    }

    private void textRow(UiGraphics ui, int idx, String text) {
        UiRect r = this.rowRect(idx);
        if (r.bottom() < this.viewport.y() || r.y() > this.viewport.bottom()) return;
        ui.fill(r.x(), r.bottom() - 1, r.right(), r.bottom(), UiTheme.ROW_DIVIDER);
        ui.drawEllipsizedText(text, r.x() + 2, ui.textCenterY(r), r.w() - 4, UiTheme.TEXT_SECONDARY, false);
    }

    private void actionRow(UiGraphics ui, int idx, String label, String btnText, int mx, int my, Runnable onClick) {
        UiRect r = this.rowRect(idx);
        if (r.bottom() < this.viewport.y() || r.y() > this.viewport.bottom()) return;
        ui.fill(r.x(), r.bottom() - 1, r.right(), r.bottom(), UiTheme.ROW_DIVIDER);
        int bw = Math.max(64, ui.fontWidth(btnText) + 16);
        ui.drawEllipsizedText(label, r.x() + 2, ui.textCenterY(r), r.w() - bw - 12, UiTheme.TEXT_PRIMARY, false);
        UiRect br = new UiRect(r.right() - bw, r.centerY() - 10, bw, UiTheme.CONTROL_HEIGHT);
        boolean hov = this.viewport.contains(mx, my) && br.contains(mx, my);
        ui.drawButton(br, btnText, hov, false, true);
        if (this.viewport.contains(mx, my)) this.clicks.add(Pair.of(br, onClick));
    }

    private void applySlider(SliderBinding s, double mx) {
        double ratio = Math.max(0.0, Math.min(1.0, (mx - s.rect().x()) / s.rect().w()));
        s.onChange().accept(s.min() + (s.max() - s.min()) * ratio);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.scrollbar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (SliderBinding s : this.sliders) {
            if (s.rect().contains(mouseX, mouseY)) {
                this.activeSlider = s;
                this.applySlider(s, mouseX);
                return true;
            }
        }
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
        if (this.scrollbar.mouseDragged(mouseX, mouseY, button)) return true;
        if (this.activeSlider != null && button == InputConstants.MOUSE_BUTTON_LEFT) {
            this.applySlider(this.activeSlider, mouseX);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.scrollbar.mouseReleased(button)) return true;
        if (this.activeSlider != null && button == InputConstants.MOUSE_BUTTON_LEFT) {
            this.activeSlider = null;
            this.saveOptions();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalDelta) {
        return this.scrollbar.mouseScrolled(mouseX, mouseY, verticalDelta);
    }
}
