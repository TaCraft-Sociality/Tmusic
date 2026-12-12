package com.tcs.tmusic.paper.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import com.tcs.tmusic.core.config.CacheManager;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.paper.ConcertoPaperPlugin;
import com.tcs.tmusic.paper.network.MusicDataPacket;
import com.tcs.tmusic.paper.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.paper.util.ComponentUtil;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public class ConcertoServerCommand {

    public static LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("tmusic-server").then(
                Commands.literal("audit").requires(source -> source.getExecutor() != null && source.getExecutor().isOp()).then(
                        Commands.argument("uuid", ArgumentTypes.uuid()).executes(context -> {
                            UUID uuid = context.getArgument("uuid", UUID.class);
                            ServerMusicNetworkHandler.passAudition(context.getSource().getSender(), uuid);
                            return 0;
                        })
                ).then(
                        Commands.literal("reject").then(
                                Commands.argument("uuid", ArgumentTypes.uuid()).executes(context -> {
                                    UUID uuid = context.getArgument("uuid", UUID.class);
                                    ServerMusicNetworkHandler.rejectAudition(context.getSource().getSender(), uuid);
                                    return 0;
                                })
                        ).then(Commands.literal("all").executes(context -> {
                            ServerMusicNetworkHandler.rejectAll(context.getSource().getSender());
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
                                        context.getSource().getSender().sendMessage(ComponentUtil.PAGE_SPLIT);
                                        for (int i = 1; i < 10 * (page - 1); ++i) {
                                            if (iterator.hasNext()) iterator.next();
                                        }
                                        for (int i = 10 * (page - 1); i < Math.min(10 * page, map.size()) && iterator.hasNext(); ++i) {
                                            Map.Entry<UUID, MusicDataPacket> entry = iterator.next();
                                            MusicDataPacket packet = entry.getValue();
                                            context.getSource().getSender().sendMessage(Component.text((i + 1) + ". ").append(chatMessageBuilder(
                                                    entry.getKey(), packet.from, packet.music.getMeta().title()
                                            )));
                                        }
                                        context.getSource().getSender().sendMessage(ComponentUtil.PAGE_SPLIT);
                                    });
                                    return 0;
                                })
                        )
                )
        ).then(
                Commands.literal("add").requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .then(Commands.argument("type", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (String t : new String[]{"permban", "permverify", "permall"}) builder.suggest(t);
                                    return builder.buildFuture();
                                })
                                .then(Commands.argument("player", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .suggests((context, builder) -> {
                                            for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) builder.suggest(p.getName());
                                            for (String n : com.tcs.tmusic.core.http.PermService.names()) builder.suggest(n);
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> {
                                            String typeRaw = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "type");
                                            String playerRaw = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "player");
                                            com.tcs.tmusic.core.http.PermService.Type type =
                                                    com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                            if (type == null) {
                                                context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                        com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                return 0;
                                            }
                                            java.util.UUID uuid = resolveUuid(playerRaw);
                                            if (uuid == null) {
                                                context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                        com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.player_not_found", playerRaw)));
                                                return 0;
                                            }
                                            com.tcs.tmusic.core.http.PermService.grant(type, uuid, playerRaw);
                                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                    com.tcs.tmusic.core.util.ServerLang.translate(
                                                            "tmusic.perm.added", typeRaw, playerRaw, uuid.toString())));
                                            return 0;
                                        })
                                )
                        )
        ).then(
                Commands.literal("remove").requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .then(Commands.argument("type", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    for (String t : new String[]{"permban", "permverify", "permall"}) builder.suggest(t);
                                    return builder.buildFuture();
                                })
                                .then(Commands.argument("player", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .suggests((context, builder) -> {
                                            for (String n : com.tcs.tmusic.core.http.PermService.names()) builder.suggest(n);
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> {
                                            String typeRaw = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "type");
                                            String playerRaw = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "player");
                                            com.tcs.tmusic.core.http.PermService.Type type =
                                                    com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                            if (type == null) {
                                                context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                        com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                return 0;
                                            }
                                            java.util.UUID uuid = resolveUuid(playerRaw);
                                            if (uuid == null) {
                                                context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                        com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.player_not_found", playerRaw)));
                                                return 0;
                                            }
                                            com.tcs.tmusic.core.http.PermService.revoke(type, uuid);
                                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                    com.tcs.tmusic.core.util.ServerLang.translate(
                                                            "tmusic.perm.removed", typeRaw, playerRaw)));
                                            return 0;
                                        })
                                )
                        )
        ).then(
                Commands.literal("reload").requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .executes(context -> {
                            ConcertoPaperPlugin.reload();
                            return 0;
                        })
        ).then(
                Commands.literal("reload-cookie").requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .executes(context -> {
                            NeteaseCloudApiClient.INSTANCE.readCookie();
                            QQMusicApiClient.INSTANCE.readCookie();
                            KuGouMusicApiClient.INSTANCE.readCookie();
                            return 0;
                        })
        ).then(
                Commands.literal("clean-cache").requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .executes(context -> {
                            CacheManager.cleanAllCache();
                            return 0;
                        })
        ).then(
                Commands.literal("fetch-radios")
                        .requires(source -> true).executes(context -> {
                            Player player = Bukkit.getPlayer(context.getSource().getSender().getName());
                            ServerMusicNetworkHandler.sendS2CPresetRadiosPacket(player);
                            return 0;
                        })
        ).then(
                Commands.literal("netease-status")
                        .requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .executes(context -> {
                            ConcertoRunner.run(() -> {
                                com.tcs.tmusic.core.http.netease.NeteaseCloudUser user =
                                        com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient.LOCAL_USER;
                                user.updateLoginStatus();
                                context.getSource().getSender().sendMessage(Component.text("[Netease] " + user.describeStatus()));
                            });
                            return 0;
                        })
        ).then(
                Commands.literal("freetime")
                        .requires(source -> source.getExecutor() != null && source.getExecutor().isOp())
                        .then(Commands.literal("add").then(
                                Commands.argument("link", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .executes(context -> {
                                            String link = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "link").trim();
                                            ConcertoRunner.run(() -> {
                                                int count = com.tcs.tmusic.core.http.FreeTimeMusicService.importLink(link);
                                                context.getSource().getSender().sendMessage(Component.translatable(
                                                        "tmusic.cmd.freetime.added", String.valueOf(count)));
                                                ServerMusicNetworkHandler.broadcastFreeTime();
                                            });
                                            return 0;
                                        })
                        ))
                        .then(Commands.literal("remove").then(
                                Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(context -> {
                                            String id = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "id");
                                            boolean ok = com.tcs.tmusic.core.http.FreeTimeMusicService.removeGroup(id);
                                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                    com.tcs.tmusic.core.util.ServerLang.translate(
                                                            ok ? "tmusic.cmd.freetime.removed" : "tmusic.cmd.freetime.not_found", id)));
                                            if (ok) ServerMusicNetworkHandler.broadcastFreeTime();
                                            return 0;
                                        })
                        ))
                        .then(Commands.literal("update").then(
                                Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(context -> {
                                            String id = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "id");
                                            com.tcs.tmusic.core.util.ConcertoRunner.run(() -> {
                                                int n = com.tcs.tmusic.core.http.FreeTimeMusicService.updateGroup(id);
                                                context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                                        com.tcs.tmusic.core.util.ServerLang.translate(
                                                                "tmusic.cmd.freetime.updated", n < 0 ? 0 : n)));
                                                if (n >= 0) ServerMusicNetworkHandler.broadcastFreeTime();
                                            });
                                            return 0;
                                        })
                        ))
                        .then(Commands.literal("clear").executes(context -> {
                            com.tcs.tmusic.core.http.FreeTimeMusicService.clearAll();
                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                    com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.cleared")));
                            ServerMusicNetworkHandler.broadcastFreeTime();
                            return 0;
                        }))
                        .then(Commands.literal("clearshared").executes(context -> {
                            com.tcs.tmusic.core.http.ShareAuditService.clearShared();
                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                    com.tcs.tmusic.core.util.ServerLang.translate("tmusic.share.cleared")));
                            ServerMusicNetworkHandler.broadcastFreeTime();
                            return 0;
                        }))
                        .then(Commands.literal("list").executes(context -> {
                            String desc = com.tcs.tmusic.core.http.FreeTimeMusicService.describeGroups();
                            context.getSource().getSender().sendMessage(net.kyori.adventure.text.Component.text(
                                    com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.list", desc)));
                            return 0;
                        }))
        ).then(
                Commands.literal("agent").requires(source -> source.getExecutor() != null && source.getExecutor().isOp()).then(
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
        ).build();
    }

    public static Component chatMessageBuilder(UUID uuid, String name, String title) {
        return Component.translatable("tmusic.audit.message", Component.text(name), Component.text(title))
                .append(Component.text("  ["))
                .append(Component.translatable("tmusic.accept")
                        .clickEvent(ClickEvent.runCommand("/tmusic-server audit " + uuid))
                        .color(TextColor.color(5635925)))
                .append(Component.text("]"))
                .append(Component.text("  ["))
                .append(Component.translatable("tmusic.reject")
                        .clickEvent(ClickEvent.runCommand("/tmusic-server audit reject " + uuid))
                        .color(TextColor.color(16733525)))
                .append(Component.text("]"));
    }

    private static java.util.UUID resolveUuid(String raw) {
        try {
            return java.util.UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {}
        org.bukkit.entity.Player p = org.bukkit.Bukkit.getPlayerExact(raw);
        if (p != null) return p.getUniqueId();
        org.bukkit.OfflinePlayer op = org.bukkit.Bukkit.getOfflinePlayer(raw);
        if (op != null && op.hasPlayedBefore()) return op.getUniqueId();
        return null;
    }
}
