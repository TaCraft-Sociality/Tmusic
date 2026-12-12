package com.tcs.tmusic.paper.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.TextColor;

public class ComponentUtil {

    public static Component PAGE_SPLIT = Component.text("==============================================").color(TextColor.color(43690));

    public static Component translatable(String key, Object... args) {
        // Resolve to a concrete string on the server so players without the mod
        // (no client language files) see readable text instead of the raw key.
        return Component.text(com.tcs.tmusic.core.util.ServerLang.translate(key, args));
    }
}
