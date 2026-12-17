package com.tcs.tmusic.core.room.agent;

import com.google.gson.JsonObject;
import com.tcs.tmusic.core.Concerto;
import com.tcs.tmusic.core.api.DynamicPath;
import com.tcs.tmusic.core.api.MusicJsonParsers;
import com.tcs.tmusic.core.config.ServerConfig;
import com.tcs.tmusic.core.music.Music;
import com.tcs.tmusic.core.music.SharedMusic;
import com.tcs.tmusic.core.player.ConcertoPlayerList;
import com.tcs.tmusic.core.player.MusicPlayerState;
import com.tcs.tmusic.core.room.MusicRoom;
import com.tcs.tmusic.core.room.MusicRoom.MusicRoomState;
import com.tcs.tmusic.core.util.ConcertoRunner;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

public class ServerMusicAgent {

    public static final UUID ROOM_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");
    public static ServerMusicAgent INSTANCE;

    public static boolean isServerAgent(UUID uuid) {
        return uuid.equals(ROOM_UUID);
    }

    public static void init(ServerNetworkBridge serverBridge, MusicRoom.ServerNetworkBridge roomServerBridge) {
        INSTANCE = new ServerMusicAgent(serverBridge, roomServerBridge);
    }

    /** Called after config/free-time playlists are loaded on startup or reload. */
    public static void autoStartIfEnabled() {
        if (INSTANCE == null || !ServerConfig.INSTANCE.options.serverMusicAgent) return;
        INSTANCE.start();
    }

    public final MusicRoom room;

    public interface ServerNetworkBridge {
        void serverSendVoteRequest(String playerName);
        /** Whether the player may approve/reject shared-playlist submissions. */
        default boolean hasAuditPermission(String playerName) { return false; }
        /** Whether the player may ban/unban players. Defaults to audit permission. */
        default boolean hasBanPermission(String playerName) { return hasAuditPermission(playerName); }
    }

    public interface ClientNetworkBridge {
        void clientSendAgentCommand(Command command, String payload);
    }

    private final ServerNetworkBridge serverBridge;

    private final Map<String, Long> addMusicTimeRecord = new ConcurrentHashMap<>();
    /** Throttles the "already in queue" notice so rapid/duplicate clicks don't spam chat. */
    private final Map<String, Long> duplicateNoticeTimeRecord = new ConcurrentHashMap<>();
    /**
     * Static (cross-instance) throttle: hot-reload can leave stale agent instances
     * that keep broadcasting the same vote/status message. Key = player|messageKey;
     * suppress duplicates within 2 seconds.
     */
    private static final Map<String, Long> MESSAGE_THROTTLE = new ConcurrentHashMap<>();
    private static final long MESSAGE_THROTTLE_MS = 2000L;
    private final ScheduledExecutorService scheduler =
            Executors.newScheduledThreadPool(2, ConcertoRunner.daemonThreadFactory("Concerto-Agent-Scheduler"));
    private final Lock voteLock = new ReentrantLock();
    private volatile boolean isVoting = false;
    private final Set<String> yesVoters = ConcurrentHashMap.newKeySet();
    private final Set<String> noVoters = ConcurrentHashMap.newKeySet();
    private ScheduledFuture<?> voteFuture;

    private ScheduledFuture<?> playNextFuture;
    /** Last track UUID skipped on a client playback-failure report; dedups reports from many listeners. */
    private volatile UUID lastFailureSkippedUuid = null;
    private Music currentMusic = null;
    /** Effective playback length in seconds for the current track (trial-aware). */
    private volatile int currentDurationSeconds = 0;
    /** Monotonic start time for the track currently advertised to clients. */
    private volatile long currentMusicStartedAtNanos = -1L;
    private UUID trackedIndex = null;
    private boolean trackedPauseState = true;
    private final AtomicBoolean isStopped = new AtomicBoolean(false);
    private final AtomicBoolean currentlyFreeTime = new AtomicBoolean(false);
    public List<Music> freeTimePlaylist = new CopyOnWriteArrayList<>();
    /** Individually manageable idle playlist groups; freeTimePlaylist is their flattened view. */
    public final List<com.tcs.tmusic.core.http.FreeTimeGroup> freeTimeGroups =
            new CopyOnWriteArrayList<>();

    /** Rebuilds the flattened playback source from all groups. */
    public void rebuildFreeTimePlaylist() {
        freeTimePlaylist.clear();
        for (com.tcs.tmusic.core.http.FreeTimeGroup group : freeTimeGroups) {
            freeTimePlaylist.addAll(group.getTracks());
        }
    }

    private ServerMusicAgent(ServerNetworkBridge serverBridge, MusicRoom.ServerNetworkBridge roomServerBridge) {
        this.serverBridge = serverBridge;
        this.room = new MusicRoom("#Server", ROOM_UUID, "#Server", roomServerBridge);
        MusicRoom.ROOMS.put(this.room.uuid, this.room);

        // Listeners for manual triggers or unexpected external state changes
        this.room.serverState.addListener(MusicPlayerState.CURRENT_INDEX,
                (o, state, oldVal, newVal) -> this.syncIndexState());
        this.room.serverState.addListener(MusicPlayerState.PAUSED,
                (o, state, oldVal, newVal) -> this.syncPauseState());
    }

    private void updateState(Consumer<MusicRoomState> consumer, List<Field> changeList) {
        this.room.serverState.set(state -> {
            consumer.accept((MusicRoomState) state);
            return state;
        }, changeList);

        if (changeList.contains(MusicRoomState.CURRENT_INDEX)) {
            this.syncIndexState();
        }
        if (changeList.contains(MusicRoomState.PAUSED)) {
            this.syncPauseState();
        }
    }

    private synchronized void syncIndexState() {
        UUID currentIndex = this.room.serverState.get().currentIndex;
        if (Objects.equals(currentIndex, this.trackedIndex)) return;
        this.trackedIndex = currentIndex;
        // A new current track means any previous client-failure skip is done;
        // allow a later repeat of that track to report a failure again.
        this.lastFailureSkippedUuid = null;
        this.resolveAndPlayCurrentMusic();
    }

    private synchronized void syncPauseState() {
        boolean paused = this.room.serverState.get().paused;
        if (paused == this.trackedPauseState) return;
        this.trackedPauseState = paused;

        if (paused) {
            if (this.playNextFuture != null) this.playNextFuture.cancel(false);
        } else {
            if (this.currentMusic != null) {
                int seconds = this.currentDurationSeconds > 0
                        ? this.currentDurationSeconds : safeDurationSeconds(this.currentMusic);
                this.schedulePlayNext(seconds, false);
            }
        }
    }

    /**
     * Same-track check: normalized title + author. Case and surrounding
     * whitespace are ignored so "多幸运 - 韩安旭" and "多幸运-韩安旭" match.
     */
    private static boolean isSameTrack(Music a, Music b) {
        if (a == null || b == null) return false;
        if (a == b) return true;
        if (a.getMeta() == null || b.getMeta() == null) return false;
        String at = norm(a.getMeta().title()), au = norm(a.getMeta().author());
        String bt = norm(b.getMeta().title()), bu = norm(b.getMeta().author());
        return !at.isEmpty() && at.equals(bt) && au.equals(bu);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /** Track length in seconds, with a sane fallback when metadata is missing. */
    private static int safeDurationSeconds(Music music) {
        try {
            if (music != null && music.getMeta() != null && music.getMeta().getDuration() != null) {
                int seconds = music.getMeta().getDuration().asSeconds();
                if (seconds > 0) return seconds;
            }
        } catch (Exception ignored) {
        }
        // Unknown duration: still advance eventually instead of never switching.
        return 180;
    }

    public void stop() {
        if (this.isStopped.getAndSet(true)) return;
        this.playbackStarted.set(false);
        if (this.playNextFuture != null) this.playNextFuture.cancel(false);

        this.updateState(s -> s.paused = true, List.of(MusicRoomState.PAUSED));
    }

    /** A guard so startup/reload only kicks playback once. */
    private final AtomicBoolean playbackStarted = new AtomicBoolean(false);

    public void start() {
        this.isStopped.set(false);
        // Idempotent: repeated calls (e.g. on reload) must not double-schedule.
        if (!this.playbackStarted.compareAndSet(false, true)) return;
        this.playNextMusic();
    }

    public void receiveVoteRequest(String playerName) {
        if (this.isVoting) {
            this.sendMessageThrottled(playerName, "tmusic.agent.vote.voting");
            return;
        }
        if (this.trackedPauseState) {
            this.sendMessageThrottled(playerName, "tmusic.not_playing");
            return;
        }
        this.voteLock.lock();
        try {
            if (this.isVoting) return;
            this.isVoting = true;
            this.yesVoters.clear();
            this.noVoters.clear();
            this.voteFuture = this.scheduler.schedule(this::endVoting, 15, TimeUnit.SECONDS);
        } finally {
            this.voteLock.unlock();
        }
        this.membersForEach(this.serverBridge::serverSendVoteRequest);
        Concerto.getLogger().info("Vote request created");
    }

    public void receiveVote(String playerName, boolean vote) {
        if (!this.isVoting) {
            this.sendMessageThrottled(playerName, "tmusic.agent.vote.ended");
            return;
        }
        if (this.yesVoters.contains(playerName) || this.noVoters.contains(playerName)) {
            this.sendMessageThrottled(playerName, "tmusic.agent.vote.duplicate");
            return;
        }

        this.voteLock.lock();
        try {
            (vote ? this.yesVoters : this.noVoters).add(playerName);
            if (this.yesVoters.size() + this.noVoters.size() >= this.getMembers().size() - 1) {
                if (this.voteFuture != null) this.voteFuture.cancel(false);
                this.endVoting();
            }
        } finally {
            this.voteLock.unlock();
        }

        this.sendMessageThrottled(playerName, "tmusic.agent.vote_for",
                Concerto.getCoreBridge().getTranslatable(vote ? "tmusic.accept" : "tmusic.reject"));
    }

    private void endVoting() {
        boolean success;
        int yes, no;
        this.voteLock.lock();
        try {
            if (!this.isVoting) return;
            this.isVoting = false;
            yes = this.yesVoters.size();
            no = this.noVoters.size();
            success = yes > no;
        } finally {
            this.voteLock.unlock();
        }

        if (success) {
            Concerto.getLogger().info("Vote: Play the next music");
            this.playNextMusic();
        } else {
            Concerto.getLogger().info("Vote: Keep current music");
        }
        this.broadcast(success ? "tmusic.agent.vote.success" : "tmusic.agent.vote.failed", yes, no);
    }

    public void playNextMusic() {
        if (this.isStopped.get()) return;

        this.updateState(s -> {
            ConcertoPlayerList list = s.musicList;
            UUID cur = s.currentIndex;
            java.util.Set<String> idle = s.freeTimeUuids;
            boolean currentlyIdle = this.currentlyFreeTime.get()
                    && cur != null && idle.contains(cur.toString());

            // Preferred next = the next USER-REQUESTED track after the current one.
            // Requested tracks are the ones NOT flagged as idle.
            UUID nextRequest = null;
            if (cur != null) {
                UUID probe = list.nextUuid(cur);
                while (probe != null) {
                    if (!idle.contains(probe.toString())) { nextRequest = probe; break; }
                    probe = list.nextUuid(probe);
                }
            } else {
                // Nothing playing: take the first requested track, if any.
                UUID probe = list.firstUuid();
                while (probe != null) {
                    if (!idle.contains(probe.toString())) { nextRequest = probe; break; }
                    probe = list.nextUuid(probe);
                }
            }

            if (nextRequest != null) {
                // Advance to the requested track, dropping every earlier entry so
                // played songs (idle or requested) don't linger in the queue.
                s.setCurrentIndex(nextRequest, 25);
                while (list.firstUuid() != null && !list.firstUuid().equals(nextRequest)) {
                    list.removeFirst();
                }
                this.currentlyFreeTime.set(false);
                return;
            }

            // No requested tracks left: fall back to an idle song.
            // If the current song is a requested one that just finished, remove it
            // so it doesn't stay in the queue.
            UUID nextIdle = this.getFreeTimeNextUuid(list, cur);
            if (nextIdle != null && !idle.contains(nextIdle.toString())) {
                // getFreeTimeNextUuid may return a requested track; pick an idle one.
                nextIdle = null;
                for (UUID probe = list.firstUuid(); probe != null; probe = list.nextUuid(probe)) {
                    if (idle.contains(probe.toString())) { nextIdle = probe; break; }
                }
            }
            if (nextIdle != null) {
                if (cur != null && !idle.contains(cur.toString())) {
                    // Remove the finished requested track before the idle one.
                    list.remove(cur);
                }
                s.setCurrentIndex(nextIdle, 25);
                this.currentlyFreeTime.set(true);
                return;
            }

            // Queue has no usable entries: repopulate from the idle playlist.
            list.clear();
            idle.clear();
            if (!this.freeTimePlaylist.isEmpty()) {
                for (Music idleMusic : this.freeTimePlaylist) {
                    UUID idleUuid = list.addLast(idleMusic);
                    idle.add(idleUuid.toString());
                }
                s.setCurrentIndex(this.getFreeTimeStartUuid(list), 25);
                this.currentlyFreeTime.set(true);
            } else {
                s.setCurrentIndex(null, 25);
                s.paused = true;
                this.currentlyFreeTime.set(false);
            }
        }, List.of(MusicRoomState.MUSIC_LIST, MusicRoomState.CURRENT_INDEX, MusicRoomState.PAUSED,
                MusicRoomState.FREE_TIME_UUIDS, MusicPlayerState.PLAYBACK_HISTORY));
    }

    private UUID getFreeTimeStartUuid(ConcertoPlayerList list) {
        return this.getFreeTimeNextUuid(list, null);
    }

    private UUID getFreeTimeNextUuid(ConcertoPlayerList list, UUID current) {
        if (ServerConfig.INSTANCE.options.freeTimePlaylistRandom) return list.randomUuid();
        UUID next = current == null ? list.firstUuid() : list.nextUuid(current);
        return next == null ? list.firstUuid() : next;
    }

    private void resolveAndPlayCurrentMusic() {
        UUID currentUUID = this.room.serverState.get().currentIndex;
        Music taskMusic = this.room.serverState.get().musicList.get(currentUUID);
        this.currentMusic = taskMusic;

        if (taskMusic == null) {
            this.currentMusicStartedAtNanos = -1L;
            this.updateState(s -> {
                s.resolvedMedia = null;
                s.resolvedStartTime = 0L;
                s.paused = true;
            }, List.of(MusicRoomState.RESOLVED_MEDIA, MusicRoomState.RESOLVED_START_TIME, MusicRoomState.PAUSED));
            return;
        }

        ConcertoRunner.run(() -> {
            try {
                JsonObject mediaJson;
                DynamicPath.ResolvedPath resolvedPath = null;
                if (ServerConfig.INSTANCE.options.musicAgentUseShared) {
                    if (!(taskMusic instanceof DynamicPath dynamicPath)) {
                        if (!Objects.equals(this.room.serverState.get().currentIndex, currentUUID)) return;
                        this.broadcast("tmusic.agent.play.failed", taskMusic.getMeta().title(), taskMusic.getMeta().author());
                        this.playNextMusic();
                        return;
                    }
                    resolvedPath = dynamicPath.resolvePath();
                    String path = resolvedPath.path();
                    if (!Objects.equals(this.room.serverState.get().currentIndex, currentUUID)) return;
                    if (path == null) {
                        this.broadcast("tmusic.agent.play.failed", taskMusic.getMeta().title(), taskMusic.getMeta().author());
                        this.playNextMusic();
                        return;
                    }
                    if (resolvedPath.trial()) {
                        this.broadcast("tmusic.player.trial");
                    }
                    mediaJson = MusicJsonParsers.to(new SharedMusic(path, taskMusic.getMeta(),
                            dynamicPath.getLastLyrics(), dynamicPath.getLastSubLyrics()));
                } else {
                    // Each client resolves the original track with its own account
                    mediaJson = MusicJsonParsers.to(taskMusic);
                }

                if (!Objects.equals(this.room.serverState.get().currentIndex, currentUUID)) return;
                if (mediaJson == null) {
                    this.broadcast("tmusic.agent.play.failed", taskMusic.getMeta().title(), taskMusic.getMeta().author());
                    this.playNextMusic();
                    return;
                }

                String media = mediaJson.toString();
                this.currentMusicStartedAtNanos = System.nanoTime();
                this.updateState(s -> {
                    s.resolvedMedia = media;
                    s.resolvedStartTime = 0L;
                    s.paused = false;
                }, List.of(MusicRoomState.RESOLVED_MEDIA, MusicRoomState.RESOLVED_START_TIME, MusicRoomState.PAUSED));

                // If the paused state is already false, syncPauseState won't schedule playNext. We must manually schedule it.
                if (!this.trackedPauseState) {
                    int seconds = safeDurationSeconds(taskMusic);
                    if (resolvedPath != null && resolvedPath.trial() && resolvedPath.durationSeconds() > 0) {
                        // Preview clips are much shorter than the full track; advance
                        // when the preview actually ends to avoid long silent gaps.
                        seconds = (int) Math.max(1L, resolvedPath.durationSeconds());
                    }
                    this.currentDurationSeconds = seconds;
                    this.schedulePlayNext(seconds, true);
                }

            } catch (Exception e) {
                if (Objects.equals(this.room.serverState.get().currentIndex, currentUUID)) {
                    Concerto.getLogger().error("Resolve media failed", e);
                    this.playNextMusic();
                }
            }
        });
    }

    /** Static throttle shared by every agent instance (survives hot reloads). */
    private static boolean messageAllowed(String player, String key) {
        String throttleKey = player + "|" + key;
        long now = System.currentTimeMillis();
        Long last = MESSAGE_THROTTLE.get(throttleKey);
        if (last != null && now - last < MESSAGE_THROTTLE_MS) return false;
        MESSAGE_THROTTLE.put(throttleKey, now);
        // Bound memory: drop very old entries.
        if (MESSAGE_THROTTLE.size() > 512) {
            MESSAGE_THROTTLE.entrySet().removeIf(e -> now - e.getValue() > 60_000L);
        }
        return true;
    }

    /** Sends a message to one player, suppressing duplicates from stale instances. */
    private void sendMessageThrottled(String player, String key, Object... args) {
        String fullKey = key + java.util.Arrays.toString(args);
        if (!messageAllowed(player, fullKey)) return;
        this.room.serverBridge.sendMessage(player, key, args);
    }

    public void broadcast(String translationKey, Object... args) {
        String fullKey = translationKey + java.util.Arrays.toString(args);
        this.membersForEach((playerName) -> {
            if (messageAllowed(playerName, fullKey)) {
                this.room.serverBridge.sendMessage(playerName, translationKey, args);
            }
        });
    }

    public boolean isMember(String playerName) {
        return this.getMembers().containsKey(playerName);
    }

    /**
     * Joins a player to the server-wide room. Everyone is allowed in — there is
     * no permission gate. Also sends the room JOIN/SYNC packets so the client
     * switches into the shared (MUSIC_AGENT) playback state automatically.
     */
    public void autoJoin(String playerName) {
        if (INSTANCE == null || !ServerConfig.INSTANCE.options.serverMusicAgent) return;
        if (!isMember(playerName)) this.room.serverOnJoin(playerName);
        this.refreshPlaybackTimestamp();
        this.room.serverBridge.sendRoomCommand(playerName, MusicRoom.Command.JOIN, ROOM_UUID.toString());
        this.room.serverBridge.sendRoomCommand(playerName, MusicRoom.Command.SYNC, this.room.serverState.buildFull().toString());
        // Re-send after a short delay: guarantees the client has processed JOIN
        // (created its room) before the authoritative state arrives, and picks up
        // any track that finished resolving in the meantime.
        ConcertoRunner.run(() -> {
            try {
                Thread.sleep(800L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (isMember(playerName)) {
                this.room.serverBridge.sendRoomCommand(playerName, MusicRoom.Command.SYNC,
                        this.room.serverState.buildFull().toString());
            }
        });
    }

    /**
     * Updates the shared position before a new agent member receives its full state.
     * The server is the only clock authority for the server-wide music agent.
     */
    public void refreshPlaybackTimestamp() {
        long startedAtNanos = this.currentMusicStartedAtNanos;
        Music music = this.currentMusic;
        if (startedAtNanos < 0L || music == null || this.room.serverState.get().paused) return;

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos);
        long durationMillis = Long.MAX_VALUE;
        if (music.getMeta() != null && music.getMeta().getDuration() != null) {
            durationMillis = music.getMeta().getDuration().asMilliseconds();
        }
        long positionMillis = Math.max(0L, Math.min(elapsedMillis, durationMillis));
        this.updateState(s -> s.resolvedStartTime = positionMillis,
                List.of(MusicRoomState.RESOLVED_START_TIME));
    }

    public void addMusic(String playerName, Music music) {
        // Tag the track with its requester so clients can display it in the queue.
        if (music != null && music.getMeta() instanceof com.tcs.tmusic.core.music.meta.music.TimelessMusicMetaData timeless) {
            timeless.setRequester(playerName);
        }
        // Reserve the cooldown slot SYNCHRONOUSLY. Otherwise rapid clicks all pass
        // the check before the async task records the timestamp, producing duplicate
        // broadcasts ("X 点歌了") and a flood of "already in queue" messages.
        long now = System.currentTimeMillis();
        long lastAdd = this.addMusicTimeRecord.getOrDefault(playerName, 0L);
        int wait = (int) (ServerConfig.INSTANCE.options.musicAgentAddTimeLimit - (now - lastAdd) / 1000L);
        if (wait > 0) {
            this.sendMessageThrottled(playerName, "tmusic.agent.add.too_quick", wait);
            return;
        }
        boolean slotReserved = this.addMusicTimeRecord.putIfAbsent(playerName, now) == null;
        if (!slotReserved) this.addMusicTimeRecord.put(playerName, now);

        ConcertoRunner.run(() -> {
            // Reject duplicates among USER-REQUESTED tracks only. Idle-playlist
            // tracks are auto-injected into the queue and must not block a player
            // from requesting the same song (otherwise a huge idle list makes
            // virtually every request look like a duplicate).
            final java.util.Set<String> idleUuids = ((MusicRoomState) this.room.serverState.get()).freeTimeUuids;
            final boolean[] duplicate = {false};
            this.room.serverState.get().musicList.forEach((uuid, queued) -> {
                if (idleUuids != null && idleUuids.contains(uuid.toString())) return;
                if (isSameTrack(queued, music)) duplicate[0] = true;
            });
            if (duplicate[0]) {
                // Throttle: at most one notice per player per 10 seconds.
                long lastNotice = this.duplicateNoticeTimeRecord.getOrDefault(playerName, 0L);
                if (System.currentTimeMillis() - lastNotice > 10_000L) {
                    this.duplicateNoticeTimeRecord.put(playerName, System.currentTimeMillis());
                    String title = music != null && music.getMeta() != null ? music.getMeta().title() : "?";
                    this.sendMessageThrottled(playerName, "tmusic.agent.add.duplicate", title);
                }
                return;
            }
            this.updateState(state -> {
                // Only jump the queue when an IDLE song is currently playing.
                // If a user-requested song is already playing, new requests must
                // be appended (addLast), not inserted at the head — otherwise the
                // second request instantly cuts off the first and leaves it stuck
                // in the queue. currentIndex being in freeTimeUuids is the reliable
                // signal (currentlyFreeTime stays true after the first request).
                boolean currentIsIdle = this.currentlyFreeTime.get()
                        && state.currentIndex != null
                        && state.freeTimeUuids.contains(state.currentIndex.toString());
                if (currentIsIdle) {
                    // Idle song playing: insert at head and play immediately, keep
                    // the idle list so playback falls back to it after the request.
                    UUID addedUuid = state.musicList.addFirst(music);
                    state.setCurrentIndex(addedUuid, 25);
                } else {
                    // A user request (or nothing) is playing: append to the END of
                    // the requested-track section, i.e. before the first idle song
                    // so requested tracks always play before idle ones.
                    UUID addedUuid;
                    UUID firstIdle = null;
                    for (UUID probe = state.musicList.firstUuid(); probe != null; probe = state.musicList.nextUuid(probe)) {
                        if (state.freeTimeUuids.contains(probe.toString())) { firstIdle = probe; break; }
                    }
                    if (firstIdle != null) {
                        addedUuid = state.musicList.addBefore(firstIdle, java.util.List.of(music)).get(0);
                    } else {
                        addedUuid = state.musicList.addLast(music);
                    }
                    if (state.currentIndex == null) {
                        state.setCurrentIndex(addedUuid, 25);
                    }
                }
            }, List.of(MusicRoomState.MUSIC_LIST, MusicRoomState.CURRENT_INDEX, MusicPlayerState.PLAYBACK_HISTORY));
            // ServerLang resolves this to readable text, so all players can see
            // who requested the track.
            this.broadcast("tmusic.agent.add", playerName, music.getMeta().title(), music.getMeta().author());
        });
    }

    public synchronized void schedulePlayNext(int delay, boolean force) {
        if (this.isStopped.get()) return;
        if (this.playNextFuture != null && !this.playNextFuture.isDone()) {
            this.playNextFuture.cancel(force);
        }
        this.playNextFuture = this.scheduler.schedule(this::playNextMusic, delay, TimeUnit.SECONDS);
    }

    public void reset() {
        this.voteLock.lock();
        try {
            this.isVoting = false;
            this.yesVoters.clear();
            this.noVoters.clear();
            if (this.voteFuture != null) this.voteFuture.cancel(true);
        } finally {
            this.voteLock.unlock();
        }

        if (this.playNextFuture != null) this.playNextFuture.cancel(true);
        this.currentMusic = null;
        this.currentMusicStartedAtNanos = -1L;
        this.currentlyFreeTime.set(false);
        this.playbackStarted.set(false);

        this.updateState(s -> {
            s.musicList.clear();
            s.freeTimeUuids.clear();
            s.setCurrentIndex(null, 25);
            s.clearPlaybackHistory();
            s.resolvedMedia = null;
            s.resolvedStartTime = 0L;
            s.paused = true;
        }, List.of(MusicRoomState.MUSIC_LIST, MusicRoomState.FREE_TIME_UUIDS, MusicRoomState.CURRENT_INDEX, MusicRoomState.RESOLVED_MEDIA,
                MusicRoomState.RESOLVED_START_TIME, MusicRoomState.PAUSED, MusicPlayerState.PLAYBACK_HISTORY));
    }

    /**
     * Permanent teardown, for server shutdown / plugin disable: clears state
     * like {@link #reset()} and then stops the scheduler threads. A fresh agent
     * (with a fresh scheduler) is created per server start, so without this the
     * old scheduler leaked two threads per integrated-server session.
     */
    public void dispose() {
        this.reset();
        this.scheduler.shutdownNow();
    }

    public Map<String, Integer> getMembers() {
        return ((MusicRoomState) this.room.serverState.get()).members;
    }

    public void membersForEach(Consumer<String> consumer) {
        this.getMembers().keySet().forEach(consumer);
    }

    public enum Command {
        NEW_VOTE,
        VOTE,
        ADD_MUSIC,
        SUBMIT_SHARE,      // player submits a track to the audit queue
        AUDIT_APPROVE,     // moderator approves pending index
        AUDIT_REJECT,      // moderator rejects pending index
        CLEAR_SHARED,      // moderator clears shared group contents
        REMOVE_SHARED,     // moderator removes one track from shared group by index
        BAN_PLAYER,        // moderator bans a player from requesting/voting
        UNBAN_PLAYER,      // moderator unbans a player
        REPORT_FAILURE,    // client reports its current track failed to play; server advances
    }

    public static void handleServerCommand(String commandString, String payload, String sender) {
        MusicRoom.ServerNetworkBridge bridge = INSTANCE == null ? null : INSTANCE.room.serverBridge;
        try {
            if (ServerMusicAgent.INSTANCE == null) {
                Concerto.getLogger().warn("Server Music Agent is null");
                return;
            }
            if (!ServerConfig.INSTANCE.options.serverMusicAgent) {
                bridge.sendMessage(sender, "tmusic.agent.not_available");
                return;
            }
            // No permission gate: anyone may use the server-wide queue. If the
            // player is not a member yet (e.g. handshake not completed), join
            // them silently so the request is accepted.
            if (!ServerMusicAgent.INSTANCE.isMember(sender)) {
                ServerMusicAgent.INSTANCE.room.serverOnJoin(sender);
                ServerMusicAgent.INSTANCE.room.serverBridge.sendRoomCommand(
                        sender, MusicRoom.Command.JOIN, ROOM_UUID.toString());
                ServerMusicAgent.INSTANCE.room.serverBridge.sendRoomCommand(
                        sender, MusicRoom.Command.SYNC, ServerMusicAgent.INSTANCE.room.serverState.buildFull().toString());
            }
            Command command = Command.valueOf(commandString.toUpperCase());
            // Banned players can still listen, but cannot request tracks, vote to
            // skip, or submit to the shared playlist.
            if (com.tcs.tmusic.core.http.BanService.isBanned(sender)
                    && (command == Command.NEW_VOTE || command == Command.VOTE
                        || command == Command.ADD_MUSIC || command == Command.SUBMIT_SHARE)) {
                bridge.sendMessage(sender, "tmusic.ban.denied");
                return;
            }
            switch (command) {
                case NEW_VOTE -> ServerMusicAgent.INSTANCE.receiveVoteRequest(sender);
                case VOTE -> ServerMusicAgent.INSTANCE.receiveVote(sender, payload.equals("1"));
                case ADD_MUSIC -> {
                    // Keep the metadata (especially duration): the server needs the
                    // track length to schedule the automatic next-song switch.
                    Music music = MusicJsonParsers.from(payload, true);
                    if (music != null) {
                        ServerMusicAgent.INSTANCE.addMusic(sender, music);
                    } else {
                        bridge.sendMessage(sender, "tmusic.agent.error");
                    }
                }
                case SUBMIT_SHARE -> {
                    Music music = MusicJsonParsers.from(payload, true);
                    if (music != null && com.tcs.tmusic.core.http.ShareAuditService.submit(sender, music)) {
                        ServerMusicNetworkAudit.notifyAuditListeners();
                        bridge.sendMessage(sender, "tmusic.share.submitted");
                    } else {
                        bridge.sendMessage(sender, "tmusic.agent.error");
                    }
                }
                case AUDIT_APPROVE, AUDIT_REJECT -> {
                    if (!INSTANCE.serverBridge.hasAuditPermission(sender)) {
                        bridge.sendMessage(sender, "tmusic.share.no_permission");
                        break;
                    }
                    String pendingId = payload.trim();
                    boolean ok = command == Command.AUDIT_APPROVE
                            ? com.tcs.tmusic.core.http.ShareAuditService.approve(pendingId)
                            : com.tcs.tmusic.core.http.ShareAuditService.reject(pendingId);
                    if (ok) {
                        ServerMusicNetworkAudit.notifyAuditListeners();
                        bridge.sendMessage(sender, command == Command.AUDIT_APPROVE
                                ? "tmusic.share.approved" : "tmusic.share.reject_done");
                    } else {
                        bridge.sendMessage(sender, "tmusic.share.audit_invalid");
                    }
                }
                case CLEAR_SHARED -> {
                    if (!INSTANCE.serverBridge.hasAuditPermission(sender)) {
                        bridge.sendMessage(sender, "tmusic.share.no_permission");
                        break;
                    }
                    com.tcs.tmusic.core.http.ShareAuditService.clearShared();
                    ServerMusicNetworkAudit.notifyAuditListeners();
                    bridge.sendMessage(sender, "tmusic.share.cleared");
                }
                case REMOVE_SHARED -> {
                    if (!INSTANCE.serverBridge.hasAuditPermission(sender)) {
                        bridge.sendMessage(sender, "tmusic.share.no_permission");
                        break;
                    }
                    int idx;
                    try { idx = Integer.parseInt(payload.trim()); } catch (Exception ex) { idx = -1; }
                    if (com.tcs.tmusic.core.http.ShareAuditService.removeShared(idx)) {
                        ServerMusicNetworkAudit.notifyAuditListeners();
                        bridge.sendMessage(sender, "tmusic.share.removed");
                    } else {
                        bridge.sendMessage(sender, "tmusic.share.audit_invalid");
                    }
                }
                case BAN_PLAYER, UNBAN_PLAYER -> {
                    if (!INSTANCE.serverBridge.hasBanPermission(sender)) {
                        bridge.sendMessage(sender, "tmusic.share.no_permission");
                        break;
                    }
                    String target = payload.trim();
                    boolean ok = command == Command.BAN_PLAYER
                            ? com.tcs.tmusic.core.http.BanService.ban(target)
                            : com.tcs.tmusic.core.http.BanService.unban(target);
                    ServerMusicNetworkAudit.notifyAuditListeners();
                    bridge.sendMessage(sender, ok
                            ? "tmusic.ban.done" : "tmusic.ban.invalid");
                }
                case REPORT_FAILURE -> {
                    // Only advance if the report refers to the track the server is
                    // currently playing, and only once per track. Multiple clients
                    // (or a late/stale report) must not skip several songs.
                    UUID reported;
                    try { reported = UUID.fromString(payload.trim()); }
                    catch (Exception ex) { break; }
                    UUID serverCurrent = INSTANCE.room.serverState.get().currentIndex;
                    if (!Objects.equals(reported, serverCurrent)) break;
                    if (Objects.equals(reported, INSTANCE.lastFailureSkippedUuid)) break;
                    INSTANCE.lastFailureSkippedUuid = reported;
                    Concerto.getLogger().info("Client playback failure for {}, advancing to next track", reported);
                    INSTANCE.playNextMusic();
                }
            }
        } catch (Exception e) {
            Concerto.getLogger().warn("Server Music Agent Error", e);
            if (bridge != null) {
                bridge.sendMessage(sender, "tmusic.room.update.fail");
            }
        }
    }

    public static void clientNewVote(ClientNetworkBridge bridge) {
        bridge.clientSendAgentCommand(Command.NEW_VOTE, "");
    }

    public static void clientVote(ClientNetworkBridge bridge, boolean vote) {
        bridge.clientSendAgentCommand(Command.VOTE, vote ? "1" : "0");
    }

    public static void clientAddMusic(ClientNetworkBridge bridge, Music music) {
        JsonObject object = MusicJsonParsers.to(music);
        if (object != null) {
            bridge.clientSendAgentCommand(Command.ADD_MUSIC, object.toString());
        }
    }

    public static void clientSubmitShare(ClientNetworkBridge bridge, Music music) {
        JsonObject object = MusicJsonParsers.to(music);
        if (object != null) {
            bridge.clientSendAgentCommand(Command.SUBMIT_SHARE, object.toString());
        }
    }

    public static void clientAudit(ClientNetworkBridge bridge, boolean approve, String pendingId) {
        bridge.clientSendAgentCommand(approve ? Command.AUDIT_APPROVE : Command.AUDIT_REJECT, pendingId);
    }

    public static void clientClearShared(ClientNetworkBridge bridge) {
        bridge.clientSendAgentCommand(Command.CLEAR_SHARED, "");
    }

    public static void clientRemoveShared(ClientNetworkBridge bridge, int index) {
        bridge.clientSendAgentCommand(Command.REMOVE_SHARED, String.valueOf(index));
    }

    public static void clientBan(ClientNetworkBridge bridge, String player, boolean ban) {
        bridge.clientSendAgentCommand(ban ? Command.BAN_PLAYER : Command.UNBAN_PLAYER, player);
    }

    public static void clientReportPlaybackFailure(ClientNetworkBridge bridge, String currentUuid) {
        bridge.clientSendAgentCommand(Command.REPORT_FAILURE, currentUuid);
    }
}
