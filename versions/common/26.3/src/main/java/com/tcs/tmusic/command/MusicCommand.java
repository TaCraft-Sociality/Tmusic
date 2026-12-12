package com.tcs.tmusic.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.SharedSuggestionProvider;
import com.tcs.tmusic.core.config.ClientConfig;

public class MusicCommand {

    public static <S extends SharedSuggestionProvider> void register(CommandDispatcher<S> dispatcher, CommandBuildContext access) {
        // Only the server-wide music-agent commands are exposed to players. Local
        // playback / playlist / room / utility commands have been removed: with a
        // server-wide agent they were useless (and ran client-side with no auth).
        LiteralCommandNode<S> node = dispatcher.register(
                LiteralArgumentBuilder.<S>literal("concerto")
                        .then(MusicRoomCommand.registerAgentCommands(
                                LiteralArgumentBuilder.<S>literal("agent")
                        ))
        );
        if (ClientConfig.INSTANCE.options.registerMusicCommand) {
            dispatcher.register(LiteralArgumentBuilder.<S>literal("music").redirect(node));
        }
    }
}
