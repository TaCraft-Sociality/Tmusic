package com.tcs.tmusic.velocity.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import com.tcs.tmusic.core.config.CacheManager;
import com.tcs.tmusic.core.http.kugou.KuGouMusicApiClient;
import com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient;
import com.tcs.tmusic.core.http.qq.QQMusicApiClient;
import com.tcs.tmusic.core.room.agent.ServerMusicAgent;
import com.tcs.tmusic.core.util.ConcertoRunner;
import com.tcs.tmusic.velocity.ConcertoVelocityPlugin;
import com.tcs.tmusic.velocity.network.MusicDataPacket;
import com.tcs.tmusic.velocity.network.ServerMusicNetworkHandler;
import com.tcs.tmusic.velocity.util.ComponentUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ConcertoServerCommand {

    public static BrigadierCommand build(ProxyServer server) {
        LiteralCommandNode<CommandSource> node = BrigadierCommand.literalArgumentBuilder("tmusic-server")
                .then(
                        BrigadierCommand.literalArgumentBuilder("audit")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .then(
                                        BrigadierCommand.requiredArgumentBuilder("uuid", StringArgumentType.word())
                                                .executes(context -> {
                                                    UUID uuid = parseUuid(context.getSource(), StringArgumentType.getString(context, "uuid"));
                                                    if (uuid != null) {
                                                        ServerMusicNetworkHandler.passAudition(context.getSource(), uuid);
                                                    }
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("reject")
                                                .then(
                                                        BrigadierCommand.requiredArgumentBuilder("uuid", StringArgumentType.word())
                                                                .executes(context -> {
                                                                    UUID uuid = parseUuid(context.getSource(), StringArgumentType.getString(context, "uuid"));
                                                                    if (uuid != null) {
                                                                        ServerMusicNetworkHandler.rejectAudition(context.getSource(), uuid);
                                                                    }
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                                .then(
                                                        BrigadierCommand.literalArgumentBuilder("all")
                                                                .executes(context -> {
                                                                    ServerMusicNetworkHandler.rejectAll(context.getSource());
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("list")
                                                .then(
                                                        BrigadierCommand.requiredArgumentBuilder("page", IntegerArgumentType.integer(1))
                                                                .executes(context -> {
                                                                    CommandSource source = context.getSource();
                                                                    int requestedPage = IntegerArgumentType.getInteger(context, "page");
                                                                    ConcertoRunner.run(() -> {
                                                                        List<Map.Entry<UUID, MusicDataPacket>> entries;
                                                                        synchronized (ServerMusicNetworkHandler.WAIT_AUDITION) {
                                                                            entries = new ArrayList<>(ServerMusicNetworkHandler.WAIT_AUDITION.entrySet());
                                                                        }
                                                                        int maxPage = Math.max(1, (int) Math.ceil(entries.size() / 10f));
                                                                        int page = Math.min(requestedPage, maxPage);
                                                                        source.sendMessage(ComponentUtil.PAGE_SPLIT);
                                                                        int start = 10 * (page - 1);
                                                                        int end = Math.min(10 * page, entries.size());
                                                                        for (int i = start; i < end; ++i) {
                                                                            Map.Entry<UUID, MusicDataPacket> entry = entries.get(i);
                                                                            MusicDataPacket packet = entry.getValue();
                                                                            source.sendMessage(Component.text((i + 1) + ". ").append(chatMessageBuilder(
                                                                                    entry.getKey(), packet.from, packet.music.getMeta().title()
                                                                            )));
                                                                        }
                                                                        source.sendMessage(ComponentUtil.PAGE_SPLIT);
                                                                    });
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                )
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("add")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .then(BrigadierCommand.requiredArgumentBuilder("type", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            for (String t : new String[]{"permban", "permverify", "permall"}) builder.suggest(t);
                                            return builder.buildFuture();
                                        })
                                        .then(BrigadierCommand.requiredArgumentBuilder("player", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> {
                                                    for (Player p : server.getAllPlayers()) builder.suggest(p.getUsername());
                                                    for (String n : com.tcs.tmusic.core.http.PermService.names())
                                                        builder.suggest(n);
                                                    return builder.buildFuture();
                                                })
                                                .executes(context -> {
                                                    String typeRaw = StringArgumentType.getString(context, "type");
                                                    String playerRaw = StringArgumentType.getString(context, "player");
                                                    com.tcs.tmusic.core.http.PermService.Type type =
                                                            com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                                    if (type == null) {
                                                        context.getSource().sendMessage(Component.text(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                        return Command.SINGLE_SUCCESS;
                                                    }
                                                    UUID uuid = resolveUuid(context.getSource(), playerRaw, server);
                                                    if (uuid == null) return Command.SINGLE_SUCCESS;
                                                    boolean added = com.tcs.tmusic.core.http.PermService.grant(type, uuid, playerRaw);
                                                    context.getSource().sendMessage(Component.text(
                                                            com.tcs.tmusic.core.util.ServerLang.translate(
                                                                    "tmusic.perm.added", typeRaw, playerRaw, uuid.toString())));
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                        )
                                )
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("remove")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .then(BrigadierCommand.requiredArgumentBuilder("type", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            for (String t : new String[]{"permban", "permverify", "permall"}) builder.suggest(t);
                                            return builder.buildFuture();
                                        })
                                        .then(BrigadierCommand.requiredArgumentBuilder("player", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> {
                                                    for (String n : com.tcs.tmusic.core.http.PermService.names()) builder.suggest(n);
                                                    return builder.buildFuture();
                                                })
                                                .executes(context -> {
                                                    String typeRaw = StringArgumentType.getString(context, "type");
                                                    String playerRaw = StringArgumentType.getString(context, "player");
                                                    com.tcs.tmusic.core.http.PermService.Type type =
                                                            com.tcs.tmusic.core.http.PermService.parseType(typeRaw);
                                                    if (type == null) {
                                                        context.getSource().sendMessage(Component.text(
                                                                com.tcs.tmusic.core.util.ServerLang.translate("tmusic.perm.invalid_type")));
                                                        return Command.SINGLE_SUCCESS;
                                                    }
                                                    UUID uuid = resolveUuid(context.getSource(), playerRaw, server);
                                                    if (uuid == null) return Command.SINGLE_SUCCESS;
                                                    com.tcs.tmusic.core.http.PermService.revoke(type, uuid);
                                                    context.getSource().sendMessage(Component.text(
                                                            com.tcs.tmusic.core.util.ServerLang.translate(
                                                                    "tmusic.perm.removed", typeRaw, playerRaw)));
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                        )
                                )
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("reload")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .executes(context -> {
                                    ConcertoVelocityPlugin.reload();
                                    return Command.SINGLE_SUCCESS;
                                })
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("reload-cookie")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .executes(context -> {
                                    NeteaseCloudApiClient.INSTANCE.readCookie();
                                    QQMusicApiClient.INSTANCE.readCookie();
                                    KuGouMusicApiClient.INSTANCE.readCookie();
                                    return Command.SINGLE_SUCCESS;
                                })
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("clean-cache")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .executes(context -> {
                                    CacheManager.cleanAllCache();
                                    return Command.SINGLE_SUCCESS;
                                })
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("fetch-radios")
                                .requires(source -> source instanceof Player)
                                .executes(context -> {
                                    if (context.getSource() instanceof Player player) {
                                        ServerMusicNetworkHandler.sendS2CPresetRadiosPacket(player);
                                    }
                                    return Command.SINGLE_SUCCESS;
                                })
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("netease-status")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .executes(context -> {
                                    ConcertoRunner.run(() -> {
                                        com.tcs.tmusic.core.http.netease.NeteaseCloudUser user =
                                                com.tcs.tmusic.core.http.netease.NeteaseCloudApiClient.LOCAL_USER;
                                        user.updateLoginStatus();
                                        context.getSource().sendMessage(Component.text("[Netease] " + user.describeStatus()));
                                    });
                                    return Command.SINGLE_SUCCESS;
                                })
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("freetime")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("add")
                                                .then(
                                                        BrigadierCommand.requiredArgumentBuilder("link", StringArgumentType.greedyString())
                                                                .executes(context -> {
                                                                    String link = StringArgumentType.getString(context, "link").trim();
                                                                    ConcertoRunner.run(() -> {
                                                                        int count = com.tcs.tmusic.core.http.FreeTimeMusicService.importLink(link);
                                                                        context.getSource().sendMessage(Component.text(
                                                                                com.tcs.tmusic.core.util.ServerLang.translate(
                                                                                        "tmusic.cmd.freetime.added", count)));
                                                                        ServerMusicNetworkHandler.broadcastFreeTime();
                                                                    });
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("remove")
                                                .then(
                                                        BrigadierCommand.requiredArgumentBuilder("id", StringArgumentType.word())
                                                                .executes(context -> {
                                                                    String id = StringArgumentType.getString(context, "id");
                                                                    boolean ok = com.tcs.tmusic.core.http.FreeTimeMusicService.removeGroup(id);
                                                                    context.getSource().sendMessage(Component.text(
                                                                            com.tcs.tmusic.core.util.ServerLang.translate(
                                                                                    ok ? "tmusic.cmd.freetime.removed" : "tmusic.cmd.freetime.not_found", id)));
                                                                    if (ok) ServerMusicNetworkHandler.broadcastFreeTime();
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("update")
                                                .then(
                                                        BrigadierCommand.requiredArgumentBuilder("id", StringArgumentType.word())
                                                                .executes(context -> {
                                                                    String id = StringArgumentType.getString(context, "id");
                                                                    ConcertoRunner.run(() -> {
                                                                        int n = com.tcs.tmusic.core.http.FreeTimeMusicService.updateGroup(id);
                                                                        context.getSource().sendMessage(Component.text(
                                                                                com.tcs.tmusic.core.util.ServerLang.translate(
                                                                                        "tmusic.cmd.freetime.updated", n < 0 ? 0 : n)));
                                                                        if (n >= 0) ServerMusicNetworkHandler.broadcastFreeTime();
                                                                    });
                                                                    return Command.SINGLE_SUCCESS;
                                                                })
                                                )
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("clear")
                                                .executes(context -> {
                                                    com.tcs.tmusic.core.http.FreeTimeMusicService.clearAll();
                                                    context.getSource().sendMessage(Component.text(
                                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.cleared")));
                                                    ServerMusicNetworkHandler.broadcastFreeTime();
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("clearshared")
                                                .executes(context -> {
                                                    com.tcs.tmusic.core.http.ShareAuditService.clearShared();
                                                    context.getSource().sendMessage(Component.text(
                                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.share.cleared")));
                                                    ServerMusicNetworkHandler.broadcastFreeTime();
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("list")
                                                .executes(context -> {
                                                    String desc = com.tcs.tmusic.core.http.FreeTimeMusicService.describeGroups();
                                                    context.getSource().sendMessage(Component.text(
                                                            com.tcs.tmusic.core.util.ServerLang.translate("tmusic.cmd.freetime.list", desc)));
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                )
                .then(
                        BrigadierCommand.literalArgumentBuilder("agent")
                                .requires(ServerMusicNetworkHandler::hasAdminPermission)
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("reset")
                                                .executes(context -> {
                                                    ServerMusicAgent.INSTANCE.reset();
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("cut")
                                                .executes(context -> {
                                                    ServerMusicAgent.INSTANCE.schedulePlayNext(0, false);
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("stop")
                                                .executes(context -> {
                                                    ServerMusicAgent.INSTANCE.stop();
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                                .then(
                                        BrigadierCommand.literalArgumentBuilder("start")
                                                .executes(context -> {
                                                    ServerMusicAgent.INSTANCE.start();
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                )
                )
                .build();

        return new BrigadierCommand(node);
    }

    /** Resolves a UUID literal or an online player name to a UUID. */
    private static UUID resolveUuid(CommandSource source, String raw, ProxyServer server) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {}
        java.util.Optional<Player> online = server.getPlayer(raw);
        if (online.isPresent()) return online.get().getUniqueId();
        source.sendMessage(Component.text(com.tcs.tmusic.core.util.ServerLang.translate(
                "tmusic.perm.player_not_found", raw)));
        return null;
    }

    private static UUID parseUuid(CommandSource source, String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            source.sendMessage(Component.text(
                    com.tcs.tmusic.core.util.ServerLang.translate("tmusic.audit.uuid_not_found")));
            return null;
        }
    }

    public static Component chatMessageBuilder(UUID uuid, String name, String title) {
        return Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.audit.message", name, title))
                .append(Component.text("  ["))
                .append(Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.accept"))
                        .clickEvent(ClickEvent.runCommand("/tmusic-server audit " + uuid))
                        .color(TextColor.color(5635925)))
                .append(Component.text("]"))
                .append(Component.text("  ["))
                .append(Component.text(com.tcs.tmusic.core.util.ServerLang.translate("tmusic.reject"))
                        .clickEvent(ClickEvent.runCommand("/tmusic-server audit reject " + uuid))
                        .color(TextColor.color(16733525)))
                .append(Component.text("]"));
    }
}
