package com.tcs.tmusic.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import com.tcs.tmusic.ConcertoClient;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.network.room.MusicRoomManager;
import com.tcs.tmusic.network.room.ServerMusicAgentManager;

public class MusicRoomCommand {

    /**
     * Appends room / server-queue subcommands to the given command builder.
     * These are merged into the main {@code music} (alias of {@code concerto})
     * command node so that both root names expose them.
     */
    public static <S extends SharedSuggestionProvider> LiteralArgumentBuilder<S> registerSubcommands(
            LiteralArgumentBuilder<S> builder) {
        return builder
                        .then(LiteralArgumentBuilder.<S>literal("create").executes(context -> {
                            LocalPlayer player = Minecraft.getInstance().player;
                            if (player == null) return -1;
                            if (checkServerAvailable(player) && checkLocal(player)) {
                                MusicRoomManager.clientCreate();
                            }
                            return 0;
                        }).then(RequiredArgumentBuilder.<S, String>argument("name", StringArgumentType.greedyString()).executes(context -> {
                            LocalPlayer player = Minecraft.getInstance().player;
                            if (player == null) return -1;
                            if (checkServerAvailable(player) && checkLocal(player)) {
                                MusicRoomManager.clientCreate(StringArgumentType.getString(context, "name"));
                            }
                            return 0;
                        }))).then(LiteralArgumentBuilder.<S>literal("join").then(
                                RequiredArgumentBuilder.<S, String>argument("uuid", StringArgumentType.string()).executes(context -> {
                                    LocalPlayer player = Minecraft.getInstance().player;
                                    if (player == null) return -1;
                                    if (checkServerAvailable(player) && checkLocal(player)) {
                                        MusicRoomManager.clientJoin(StringArgumentType.getString(context, "uuid"));
                                    }
                                    return 0;
                                })
                        )).then(LiteralArgumentBuilder.<S>literal("quit").executes(context -> {
                            MusicRoomManager.clientQuit();
                            return 0;
                        })).then(LiteralArgumentBuilder.<S>literal("remove").executes(context -> {
                            MusicRoomManager.clientRemove();
                            return 0;
                        })).then(LiteralArgumentBuilder.<S>literal("members").executes(context -> {
                            LocalPlayer player = Minecraft.getInstance().player;
                            if (player == null) return -1;
                            if (MusicRoom.CLIENT_ROOM != null) {
                                player.sendSystemMessage(Component.translatable(
                                        "tmusic.room.members", MusicRoom.CLIENT_ROOM.clientGetOwner(),
                                        String.join(",", MusicRoom.CLIENT_ROOM.clientGetMembers().keySet())
                                ));
                            }
                            return 0;
                        })).then(LiteralArgumentBuilder.<S>literal("op").then(
                                RequiredArgumentBuilder.<S, String>argument("player", StringArgumentType.string()).executes(context -> {
                                    MusicRoomManager.clientSetOp(StringArgumentType.getString(context, "player"));
                                    return 0;
                                })
                        )).then(LiteralArgumentBuilder.<S>literal("rename").then(
                                RequiredArgumentBuilder.<S, String>argument("name", StringArgumentType.greedyString()).executes(context -> {
                                    MusicRoom.MusicRoomState room = MusicRoom.clientGetRoomState();
                                    if (room != null && MusicRoom.CLIENT_ROOM != null && MusicRoom.CLIENT_ROOM.permission >= 2) {
                                        MusicRoom.clientSetRoomInfo(StringArgumentType.getString(context, "name"), room.visible, room.joinable);
                                    }
                                    return 0;
                                })
                        )).then(registerAgentCommands(
                                LiteralArgumentBuilder.<S>literal("agent")
                        ));
    }

    /** Registers the only client command kept: the skip-vote. Joining is automatic. */
    public static <S extends SharedSuggestionProvider> LiteralArgumentBuilder<S> registerAgentCommands(
            LiteralArgumentBuilder<S> agentBuilder) {
        return agentBuilder.then(
                        LiteralArgumentBuilder.<S>literal("vote").executes(context -> {
                            LocalPlayer player = Minecraft.getInstance().player;
                            if (player == null) return -1;
                            if (checkServerAvailable(player) && checkAgent(player)) {
                                ServerMusicAgentManager.clientNewVote();
                            }
                            return 0;
                        }).then(
                                RequiredArgumentBuilder.<S, Boolean>argument("vote", BoolArgumentType.bool()).executes(context -> {
                                    LocalPlayer player = Minecraft.getInstance().player;
                                    if (player == null) return -1;
                                    if (checkServerAvailable(player) && checkAgent(player)) {
                                        ServerMusicAgentManager.clientVote(BoolArgumentType.getBool(context, "vote"));
                                    }
                                    return 0;
                                })
                        )
                );
    }

    public static boolean checkServerAvailable(LocalPlayer player) {
        if (!ConcertoClient.isServerAvailable()) {
            player.sendSystemMessage(Component.translatable("tmusic.not_available"));
            return false;
        }
        return true;
    }

    public static boolean checkLocal(LocalPlayer player) {
        if (MusicRoom.clientGetState() == MusicRoom.ClientState.LOCAL) {
            return true;
        } else {
            player.sendSystemMessage(Component.translatable("tmusic.agent.occupied"));
            return false;
        }
    }

    public static boolean checkAgent(LocalPlayer player) {
        if (MusicRoom.clientGetState() == MusicRoom.ClientState.MUSIC_AGENT) {
            return true;
        } else {
            player.sendSystemMessage(Component.translatable("tmusic.agent.not_in"));
            return false;
        }
    }
}
