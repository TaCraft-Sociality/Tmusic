package com.tcs.tmusic.screen.widget;

import net.minecraft.network.chat.Component;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.meta.music.MusicMetaData;
import com.tcs.tmusic.core.util.Pair;

import java.util.UUID;

public class MusicWithUUIDListWidget extends ConcertoListWidget<Pair<Music, UUID>> {

    public MusicWithUUIDListWidget(int width, int height, int top, int itemHeight) {
        this(width, height, top, itemHeight, 0xffffffff);
    }

    @Override
    public Component getNarration(int index, Pair<Music, UUID> t) {
        if (t.getFirst().isMetaLoaded()) {
            MusicMetaData meta = t.getFirst().getMeta();
            return Component.literal(meta.title() + " - " + meta.getSource());
        } else {
            return Component.translatable("tmusic.loading");
        }
    }

    public MusicWithUUIDListWidget(int width, int height, int top, int itemHeight, int color) {
        super(width, height, top, itemHeight, color);
    }
}
