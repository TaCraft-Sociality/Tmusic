package com.tcs.tmusic.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.player.MusicPlayer;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.network.ClientMusicNetworkHandler;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Inject(at = @At("TAIL"), method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V")
    public void disconnectInject(Screen disconnectionScreen, boolean transferring, CallbackInfo ci) {
        ConcertoClient.serverAvailable = false;
        ClientMusicNetworkHandler.WAIT_CONFIRMATION.clear();
        ClientMusicNetworkHandler.WAIT_AUDITION.clear();
        // Detach the room and STOP the audio engine directly. In the server-wide
        // music room the engine is driven by the room's resolvedMedia, so merely
        // setting paused on the (now-local) state record never reaches it.
        MusicRoom.CLIENT_ROOM = null;
        MusicPlayer.INSTANCE.stop();
        ConcertoClient.LOGGER.info("Exited from server. Functions of server side are unavailable now.");
    }

    @Inject(at = @At("HEAD"), method = "disconnectFromWorld")
    private static void disconnectInject(CallbackInfo ci) {
        ConcertoRunner.run(() -> {
            MusicPlayer.INSTANCE.stop();
        });
    }

    /**
     * Runs once on the quit path: destroy() calls close() to release the
     * game's resources (and only exits the JVM afterwards). Release Concerto's
     * audio device, thread pools and log file here so quitting never leaves
     * audio playing or a pinned javaw.exe behind. shutdownAll() is idempotent
     * and never throws.
     */
    @Inject(at = @At("HEAD"), method = "close()V")
    public void closeInject(CallbackInfo ci) {
        MusicPlayer.shutdownAll();
        ConcertoClient.LOGGER.info("Client is closing, Concerto resources released.");
    }
}
