package com.tcs.tmusic.screen.modern.ui;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.list.Playlist;
import com.tcs.tmusic.screen.modern.ConcertoWorkspaceScreen;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Host contract exposed by ConcertoWorkspaceScreen to its child panes and modals.
 */
public interface WorkspaceHost {

    Screen asScreen();

    void switchTab(ConcertoWorkspaceScreen.WorkspaceTab tab);

    void showToast(String message);

    void openTrackInfo(Music music);

    void openShareTrack(Music music);

    void openAuditModal(boolean canAudit, java.util.List<com.tcs.tmusic.screen.modern.modal.AuditModal.Entry> entries, Runnable onChanged);

    void openBanModal(boolean canManage, java.util.List<String> banned);

    void openRenameTrack(UUID uuid, Music music);

    void openPlaylistPreview(Playlist playlist);

    void openLoginModal(ConcertoWorkspaceScreen.OnlineSource source, Runnable onSuccess);

    void openConfirmModal(String title, String message, Runnable onConfirm);

    void openTextInputModal(String titleKey, String hintKey, int maxLength, String initialValue, Consumer<String> onSave);

    void closeModal();

    void registerEditBox(EditBox box);

    void removeEditBox(EditBox box);

    void focusEditBox(EditBox box);

    void exitPreviewToClassic(boolean persistDisable);

    void importDraggedFiles(List<Path> paths);
}
