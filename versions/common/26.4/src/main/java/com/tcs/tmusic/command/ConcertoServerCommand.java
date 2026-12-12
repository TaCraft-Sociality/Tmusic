package com.tcs.tmusic.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import com.tcs.tmusic.ConcertoServer;
import com.tcs.tmusic.core.config.CacheManager;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.network.MusicDataPacket;
import com.tcs.tmusic.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.util.CommandUtil;
import com.tcs.tmusic.util.ComponentUtil;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public class ConcertoServerCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext access,
                                Commands.CommandSelection environment) {
        dispatcher.register(
                Commands.literal("tmusic-server").then(
                        Commands.literal("audit").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)).then(
                                Commands.argument("uuid", UuidArgument.uuid()).executes(context -> {
                                    UUID uuid = UuidArgument.getUuid(context, "uuid");
                                    ServerMusicNetworkHandler.passAudition(context.getSource().getPlayer(), uuid);
                                    return 0;
                                })
                        ).then(
                                Commands.literal("reject").then(
                                        Commands.argument("uuid", UuidArgument.uuid()).executes(context -> {
                                            UUID uuid = UuidArgument.getUuid(context, "uuid");
                                            ServerMusicNetworkHandler.rejectAudition(context.getSource().getPlayer(), uuid);
                                            return 0;
                                        })
                                ).then(Commands.literal("all").executes(context -> {
                                    ServerMusicNetworkHandler.rejectAll(context.getSource().getPlayer());
                                    return 0;
                                }))
                        ).then(
                                Commands.literal("list").then(
                                        Commands.argument("page", IntegerArgumentType.integer(1)).executes(context -> {
                                            ConcertoRunner.run(() -> {
                                                int page = IntegerArgumentType.getInteger(context, "page");
                                                Map<UUID, MusicDataPacket> map = ServerMusicNetworkHandler.WAIT_AUDITION;
                                                Iterator<Map.Entry<UUID, MusicDataPacket>> iterator = map.entrySet().iterator();
                                                page = Math.min(page, (int) Math.ceil(map.size() / 10f));
                                                CommandUtil.commandMessageServer(context, CommandUtil.PAGE_SPLIT);
                                                for (int i = 1; i < 10 * (page - 1); ++i) {
                                                    if (iterator.hasNext()) iterator.next();
                                                }
                                                for (int i = 10 * (page - 1); i < Math.min(10 * page, map.size()) && iterator.hasNext(); ++i) {
                                                    Map.Entry<UUID, MusicDataPacket> entry = iterator.next();
                                                    MusicDataPacket packet = entry.getValue();
                                                    CommandUtil.commandMessageServer(context, Component.literal((i + 1) + ". ").append(chatMessageBuilder(
                                                            entry.getKey(), packet.from, packet.music.getMeta().title()
                                                    )));
                                                }
                                                CommandUtil.commandMessageServer(context, CommandUtil.PAGE_SPLIT);
                                            });
                                            return 0;
                                        })
                                )
                        )
                ).then(
                        Commands.literal("reload").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> {
                                    ConcertoServer.reload();
                                    return 0;
                                })
                ).then(
                        Commands.literal("reload-cookie").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> {
                                    NeteaseCloudApiClient.INSTANCE.readCookie();
                                    QQMusicApiClient.INSTANCE.readCookie();
                                    KuGouMusicApiClient.INSTANCE.readCookie();
                                    return 0;
                                })
                ).then(
                        Commands.literal("clean-cache").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> {
                                    CacheManager.cleanAllCache();
                                    return 0;
                                })
                ).then(
                        Commands.literal("add").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((context, builder) -> net.minecraft.commands.suggestions.SuggestionContext.suggest(
                                                new String[]{"permban", "permverify", "permall"}, builder))
                                        .then(Commands.argument("player", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> {
                                                    java.util.List<String> names = new java.util.ArrayList<>(
                                                            com.tcs.tmusic.core.http.PermService.names());
                                                    for (net.minecraft.server.level.ServerPlayer p
                                                            : context.getSource().getServer().getPlayerList().getPlayers()) {
                                                        names.add(p.getName().getString());
                                                    }
                                                    return net.minecraft.commands.suggestions.SuggestionContext.suggest(names, builder);
                                                })
                                                .executes(context -> {
                                                    String typeRaw = StringArgumentType.getString(context, "type");
                                                    String playerRaw = StringArgumentType.getString(context, "player");
                                                    com.tcs.tmusic.core.http.PermService.Type type =
                                                            com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                                    if (type == null) {
                                                        context.getSource().sendSystemMessage(Component.literal(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                        return 0;
                                                    }
                                                    java.util.UUID uuid = resolveUuid(playerRaw, context.getSource().getPlayer());
                                                    if (uuid == null) {
                                                        context.getSource().sendSystemMessage(Component.literal(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.player_not_found", playerRaw)));
                                                        return 0;
                                                    }
                                                    com.tcs.tmusic.core.http.PermService.grant(type, uuid, playerRaw);
                                                    context.getSource().sendSystemMessage(Component.literal(
                                                            com.tcs.tmusic.core.util.ServerLang.translate(
                                                                    "tmusic.perm.added", typeRaw, playerRaw, uuid.toString())));
                                                    return 0;
                                                })
                                        )
                                )
                ).then(
                        Commands.literal("remove").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((context, builder) -> net.minecraft.commands.suggestions.SuggestionContext.suggest(
                                                new String[]{"permban", "permverify", "permall"}, builder))
                                        .then(Commands.argument("player", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> net.minecraft.commands.suggestions.SuggestionContext.suggest(
                                                        com.tcs.tmusic.core.http.PermService.names(), builder))
                                                .executes(context -> {
                                                    String typeRaw = StringArgumentType.getString(context, "type");
                                                    String playerRaw = StringArgumentType.getString(context, "player");
                                                    com.tcs.tmusic.core.http.PermService.Type type =
                                                            com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                                    if (type == null) {
                                                        context.getSource().sendSystemMessage(Component.literal(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                        return 0;
                                                    }
                                                    java.util.UUID uuid = resolveUuid(playerRaw, context.getSource().getPlayer());
                                                    if (uuid == null) {
                                                        context.getSource().sendSystemMessage(Component.literal(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.player_not_found", playerRaw)));
                                                        return 0;
                                                    }
                                                    com.tcs.tmusic.core.http.PermService.revoke(type, uuid);
                                                    context.getSource().sendSystemMessage(Component.literal(
                                                            com.tcs.tmusic.core.util.ServerLang.translate(
                                                                    "tmusic.perm.removed", typeRaw, playerRaw)));
                                                    return 0;
                                                })
                                        )
                                )
                ).then(
                        Commands.literal("fetch-radios")
                                .requires(source -> true).executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayer();
                                    if (player != null) ServerMusicNetworkHandler.sendS2CPresetRadiosPacket(player);
                                    return 0;
                                })
                ).then(
                        Commands.literal("netease-status")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(context -> {
                                    ConcertoRunner.run(() -> {
                                        com.tcs.tmusic.core.http.netease.NeteaseCloudUser user =
                                                com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient.LOCAL_USER;
                                        user.updateLoginStatus();
                                        context.getSource().sendSystemMessage(Component.literal("[Netease] " + user.describeStatus()));
                                    });
                                    return 0;
                                })
                ).then(
                        Commands.literal("freetime")
                                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .then(Commands.literal("add").then(
                                        Commands.argument("link", StringArgumentType.greedyString()).executes(context -> {
                                            String link = StringArgumentType.getString(context, "link").trim();
                                            ConcertoRunner.run(() -> {
                                                int count = com.tcs.tmusic.core.http.FreeTimeMusicService.importLink(link);
                                                context.getSource().sendSystemMessage(Component.literal(
                                                        com.tcs.tmusic.core.util.ServerLang.translate(
                                                                "tmusic.cmd.freetime.added", count)));
                                                ServerPlayer executor = context.getSource().getPlayer();
                                                if (executor != null) {
                                                    ServerMusicNetworkHandler.broadcastFreeTime(executor.level().getServer().getPlayerList().getPlayers());
                                                }
                                            });
                                            return 0;
                                        })
                                ))
                                .then(Commands.literal("remove").then(
                                        Commands.argument("id", StringArgumentType.word()).executes(context -> {
                                            String id = StringArgumentType.getString(context, "id");
                                            boolean ok = com.tcs.tmusic.core.http.FreeTimeMusicService.removeGroup(id);
                                            context.getSource().sendSystemMessage(Component.literal(
                                                    com.tcs.tmusic.core.util.ServerLang.translate(
                                                            ok ? "tmusic.cmd.freetime.removed" : "tmusic.cmd.freetime.not_found", id)));
                                            ServerPlayer executor = context.getSource().getPlayer();
                                            if (ok && executor != null) {
                                                ServerMusicNetworkHandler.broadcastFreeTime(executor.level().getServer().getPlayerList().getPlayers());
                                            }
                                            return 0;
                                        })
                                ))
                                .then(Commands.literal("update").then(
                                        Commands.argument("id", StringArgumentType.word()).executes(context -> {
                                            String id = StringArgumentType.getString(context, "id");
                                            com.tcs.tmusic.core.util.ConcertoRunner.run(() -> {
                                                int n = com.tcs.tmusic.core.http.FreeTimeMusicService.updateGroup(id);
                                                context.getSource().sendSystemMessage(Component.literal(
                                                        com.tcs.tmusic.core.util.ServerLang.translate(
                                                                "tmusic.cmd.freetime.updated", n < 0 ? 0 : n)));
                                                ServerPlayer executor = context.getSource().getPlayer();
                                                if (n >= 0 && executor != null) {
                                                    ServerMusicNetworkHandler.broadcastFreeTime(
                                                            executor.level().getServer().getPlayerList().getPlayers());
                                                }
                                            });
                                            return 0;
                                        })
                                ))
                                .then(Commands.literal("clear").executes(context -> {
                                    com.tcs.tmusic.core.http.FreeTimeMusicService.clearAll();
                                    context.getSource().sendSystemMessage(Component.literal(
                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.cleared")));
                                    ServerPlayer executor = context.getSource().getPlayer();
                                    if (executor != null) {
                                        ServerMusicNetworkHandler.broadcastFreeTime(executor.level().getServer().getPlayerList().getPlayers());
                                    }
                                    return 0;
                                }))
                                .then(Commands.literal("clearshared").executes(context -> {
                                    com.tcs.tmusic.core.http.ShareAuditService.clearShared();
                                    context.getSource().sendSystemMessage(Component.literal(
                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.share.cleared")));
                                    ServerPlayer executor = context.getSource().getPlayer();
                                    if (executor != null) {
                                        ServerMusicNetworkHandler.broadcastFreeTime(executor.level().getServer().getPlayerList().getPlayers());
                                    }
                                    return 0;
                                }))
                                .then(Commands.literal("list").executes(context -> {
                                    String desc = com.tcs.tmusic.core.http.FreeTimeMusicService.describeGroups();
                                    context.getSource().sendSystemMessage(Component.literal(
                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.list", desc)));
                                    return 0;
                                }))
                ).then(
                        Commands.literal("agent").requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)).then(
                                Commands.literal("reset").executes(context -> {
                                    ServerMusicAgent.INSTANCE.reset();
                                    return 0;
                                })
                        ).then(
                                Commands.literal("cut").executes(context -> {
                                    ServerMusicAgent.INSTANCE.schedulePlayNext(0, false);
                                    return 0;
                                })
                        ).then(
                                Commands.literal("stop").executes(context -> {
                                    ServerMusicAgent.INSTANCE.stop();
                                    return 0;
                                })
                        ).then(
                                Commands.literal("start").executes(context -> {
                                    ServerMusicAgent.INSTANCE.start();
                                    return 0;
                                })
                        )
                )
        );
    }

    public static Component chatMessageBuilder(UUID uuid, String name, String title) {
        return Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.audit.message", name, title))
                .append(Component.literal("  ["))
                .append(Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.accept")).setStyle(
                        ComponentUtil.getRunCommandStyle("/tmusic-server audit " + uuid).withColor(ChatFormatting.GREEN)))
                .append(Component.literal("]"))
                .append(Component.literal("  ["))
                .append(Component.literal(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.reject")).setStyle(
                        ComponentUtil.getRunCommandStyle("/tmusic-server audit reject " + uuid).withColor(ChatFormatting.RED)))
                .append(Component.literal("]"));
    }

    private static UUID resolveUuid(String raw, net.minecraft.server.level.ServerPlayer source) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {}
        if (source != null && source.level() != null) {
            net.minecraft.server.level.ServerPlayer p = source.level().getServer().getPlayerList().getPlayerByName(raw);
            if (p != null) return p.getUUID();
        }
        return null;
    }
}
