package dev.otectus.mcaactivities.game;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Server-thread authoritative reservation registry for physical tabletop boards and paired clocks.
 *
 * <p>Guarantees:
 * <ul>
 *   <li>At most one live reservation/match per {@link BoardKey} (dimension + immutable coordinates,
 *       explicitly supporting {@code BlockPos.ZERO}).</li>
 *   <li>At most one live reservation per paired clock {@link BoardKey}.</li>
 *   <li>At most one conflicting tabletop reservation per actor UUID.</li>
 *   <li>Monotonically increasing board generation tokens to reject stale workers and late packets.</li>
 *   <li>Atomic acquire/promote/release across all reverse indexes.</li>
 * </ul>
 */
public final class BoardReservationService {

    public enum Kind {
        INVITATION_HOLD,
        ACTIVE_MATCH,
        PAUSED_RECOVERY
    }

    public record BoardKey(String dimensionId, int x, int y, int z) {
        public BoardKey {
            Objects.requireNonNull(dimensionId, "dimensionId");
        }

        public static BoardKey of(ServerLevel level, BlockPos pos) {
            return new BoardKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
        }

        public static BoardKey of(String dimensionId, BlockPos pos) {
            return new BoardKey(dimensionId, pos.getX(), pos.getY(), pos.getZ());
        }

        public BlockPos toBlockPos() {
            return new BlockPos(x, y, z);
        }

        public String compactLabel() {
            return dimensionId + "@" + x + "," + y + "," + z;
        }
    }

    public record Reservation(
            BoardKey boardKey,
            String gameId,
            String bridgeId,
            String blockFingerprint,
            Kind kind,
            UUID ownerId,
            UUID activityId,
            UUID matchId,
            Set<UUID> actorIds,
            long generation,
            long createdTick,
            long expiresTick,
            BoardKey pairedClockKey
    ) {
        public Reservation {
            Objects.requireNonNull(boardKey, "boardKey");
            Objects.requireNonNull(gameId, "gameId");
            Objects.requireNonNull(bridgeId, "bridgeId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(ownerId, "ownerId");
            blockFingerprint = blockFingerprint == null ? "" : blockFingerprint;
            actorIds = actorIds == null ? Set.of() : Collections.unmodifiableSet(new HashSet<>(actorIds));
        }

        public boolean isExpired(long currentTick) {
            return expiresTick > 0L && currentTick >= expiresTick;
        }

        public boolean involvesActor(UUID actorId) {
            return actorId != null && actorIds.contains(actorId);
        }
    }

    public record ReserveOutcome(boolean success, Reservation reservation, String failureReason) {
        public static ReserveOutcome ok(Reservation r) { return new ReserveOutcome(true, r, ""); }
        public static ReserveOutcome fail(String reason) { return new ReserveOutcome(false, null, reason); }
    }

    private final AtomicLong generationCounter = new AtomicLong(1L);
    private final Map<BoardKey, Reservation> byBoard = new HashMap<>();
    private final Map<BoardKey, BoardKey> clockToBoard = new HashMap<>();
    private final Map<UUID, BoardKey> matchToBoard = new HashMap<>();
    private final Map<UUID, BoardKey> activityToBoard = new HashMap<>();
    private final Map<UUID, BoardKey> ownerToBoard = new HashMap<>();
    private final Map<UUID, BoardKey> actorToBoard = new HashMap<>();

    public synchronized void clear() {
        byBoard.clear();
        clockToBoard.clear();
        matchToBoard.clear();
        activityToBoard.clear();
        ownerToBoard.clear();
        actorToBoard.clear();
    }

    public synchronized long nextGeneration() {
        return generationCounter.getAndIncrement();
    }

    public synchronized void advanceGenerationPast(long minGeneration) {
        generationCounter.updateAndGet(cur -> Math.max(cur, minGeneration + 1L));
    }

    public synchronized Optional<Reservation> getByBoard(BoardKey key) {
        return Optional.ofNullable(byBoard.get(key));
    }

    public synchronized Optional<Reservation> getByBoard(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return Optional.empty();
        return Optional.ofNullable(byBoard.get(BoardKey.of(level, pos)));
    }

    public synchronized Optional<Reservation> getByClock(BoardKey clockKey) {
        BoardKey board = clockToBoard.get(clockKey);
        return board == null ? Optional.empty() : Optional.ofNullable(byBoard.get(board));
    }

    public synchronized Optional<Reservation> getByClock(ServerLevel level, BlockPos clockPos) {
        if (level == null || clockPos == null) return Optional.empty();
        return getByClock(BoardKey.of(level, clockPos));
    }

    public synchronized Optional<Reservation> getByMatch(UUID matchId) {
        BoardKey board = matchToBoard.get(matchId);
        return board == null ? Optional.empty() : Optional.ofNullable(byBoard.get(board));
    }

    public synchronized Optional<Reservation> getByActivity(UUID activityId) {
        BoardKey board = activityToBoard.get(activityId);
        return board == null ? Optional.empty() : Optional.ofNullable(byBoard.get(board));
    }

    public synchronized Optional<Reservation> getByActor(UUID actorId) {
        BoardKey board = actorToBoard.get(actorId);
        return board == null ? Optional.empty() : Optional.ofNullable(byBoard.get(board));
    }

    public synchronized boolean isBoardReserved(BoardKey key) {
        return byBoard.containsKey(key);
    }

    public synchronized boolean isClockReserved(BoardKey clockKey) {
        return clockToBoard.containsKey(clockKey);
    }

    public synchronized Collection<Reservation> allReservations() {
        return List.copyOf(byBoard.values());
    }

    /**
     * Atomically reserves a board, optional paired clock, and all actor slots.
     * On any conflict, leaves state completely unchanged.
     */
    public synchronized ReserveOutcome reserve(
            BoardKey boardKey,
            String gameId,
            String bridgeId,
            String blockFingerprint,
            Kind kind,
            UUID ownerId,
            UUID activityId,
            UUID matchId,
            Collection<UUID> actorIds,
            long createdTick,
            long expiresTick,
            BoardKey pairedClockKey,
            long forcedGeneration
    ) {
        if (boardKey == null || gameId == null || bridgeId == null || ownerId == null) {
            return ReserveOutcome.fail("invalid_reservation_args");
        }
        if (byBoard.containsKey(boardKey)) {
            return ReserveOutcome.fail("board_already_reserved");
        }
        if (pairedClockKey != null && clockToBoard.containsKey(pairedClockKey)) {
            return ReserveOutcome.fail("clock_already_reserved");
        }
        if (matchId != null && matchToBoard.containsKey(matchId)) {
            return ReserveOutcome.fail("match_already_bound");
        }
        if (activityId != null && activityToBoard.containsKey(activityId)) {
            return ReserveOutcome.fail("activity_already_bound");
        }
        Set<UUID> uniqueActors = new HashSet<>();
        if (actorIds != null) {
            for (UUID actor : actorIds) {
                if (actor == null) continue;
                if (actorToBoard.containsKey(actor)) {
                    return ReserveOutcome.fail("actor_already_reserved");
                }
                uniqueActors.add(actor);
            }
        }

        long gen = forcedGeneration > 0L ? forcedGeneration : nextGeneration();
        if (forcedGeneration > 0L) {
            advanceGenerationPast(forcedGeneration);
        }

        Reservation res = new Reservation(
                boardKey, gameId, bridgeId, blockFingerprint, kind,
                ownerId, activityId, matchId, uniqueActors,
                gen, createdTick, expiresTick, pairedClockKey);
        index(res);
        return ReserveOutcome.ok(res);
    }

    /**
     * Promotes or updates an existing board reservation atomically (e.g. invitation hold -> active match,
     * active match -> rematch with new matchId and bumped generation, or active -> paused recovery).
     */
    public synchronized ReserveOutcome replaceReservation(
            BoardKey boardKey,
            long expectedGeneration,
            Kind newKind,
            UUID newOwnerId,
            UUID newActivityId,
            UUID newMatchId,
            Collection<UUID> newActors,
            long nowTick,
            long newExpiresTick,
            BoardKey newClockKey,
            String newFingerprint,
            boolean bumpGeneration
    ) {
        Reservation current = byBoard.get(boardKey);
        if (current == null) {
            return ReserveOutcome.fail("reservation_not_found");
        }
        if (expectedGeneration > 0L && current.generation() != expectedGeneration) {
            return ReserveOutcome.fail("stale_generation");
        }

        // Validate external conflicts (ignoring slots owned by `current`).
        if (newClockKey != null) {
            BoardKey existingClockOwner = clockToBoard.get(newClockKey);
            if (existingClockOwner != null && !existingClockOwner.equals(boardKey)) {
                return ReserveOutcome.fail("clock_already_reserved");
            }
        }
        if (newMatchId != null) {
            BoardKey existingMatchOwner = matchToBoard.get(newMatchId);
            if (existingMatchOwner != null && !existingMatchOwner.equals(boardKey)) {
                return ReserveOutcome.fail("match_already_bound");
            }
        }
        if (newActivityId != null) {
            BoardKey existingActOwner = activityToBoard.get(newActivityId);
            if (existingActOwner != null && !existingActOwner.equals(boardKey)) {
                return ReserveOutcome.fail("activity_already_bound");
            }
        }
        Set<UUID> actorSet = new HashSet<>();
        if (newActors != null) {
            for (UUID actor : newActors) {
                if (actor == null) continue;
                BoardKey existingActorOwner = actorToBoard.get(actor);
                if (existingActorOwner != null && !existingActorOwner.equals(boardKey)) {
                    return ReserveOutcome.fail("actor_already_reserved");
                }
                actorSet.add(actor);
            }
        }

        unindex(current);
        long gen = bumpGeneration ? nextGeneration() : current.generation();
        Reservation updated = new Reservation(
                boardKey,
                current.gameId(),
                current.bridgeId(),
                newFingerprint != null ? newFingerprint : current.blockFingerprint(),
                newKind,
                newOwnerId != null ? newOwnerId : current.ownerId(),
                newActivityId,
                newMatchId,
                actorSet,
                gen,
                nowTick,
                newExpiresTick,
                newClockKey
        );
        index(updated);
        return ReserveOutcome.ok(updated);
    }

    /** Detaches only the paired clock from a reservation (e.g. when a paired clock block is broken). */
    public synchronized Optional<Reservation> detachClock(BoardKey boardKey) {
        Reservation current = byBoard.get(boardKey);
        if (current == null || current.pairedClockKey() == null) return Optional.ofNullable(current);
        unindex(current);
        Reservation updated = new Reservation(
                current.boardKey(), current.gameId(), current.bridgeId(), current.blockFingerprint(),
                current.kind(), current.ownerId(), current.activityId(), current.matchId(),
                current.actorIds(), current.generation(), current.createdTick(), current.expiresTick(), null);
        index(updated);
        return Optional.of(updated);
    }

    public synchronized Optional<Reservation> releaseBoard(BoardKey boardKey) {
        Reservation removed = byBoard.get(boardKey);
        if (removed == null) return Optional.empty();
        unindex(removed);
        return Optional.of(removed);
    }

    public synchronized Optional<Reservation> releaseByMatch(UUID matchId) {
        BoardKey board = matchToBoard.get(matchId);
        return board == null ? Optional.empty() : releaseBoard(board);
    }

    public synchronized Optional<Reservation> releaseByActivity(UUID activityId) {
        BoardKey board = activityToBoard.get(activityId);
        return board == null ? Optional.empty() : releaseBoard(board);
    }

    public synchronized Optional<Reservation> releaseByOwner(UUID ownerId) {
        BoardKey board = ownerToBoard.get(ownerId);
        return board == null ? Optional.empty() : releaseBoard(board);
    }

    public synchronized List<Reservation> expireStale(long currentTick) {
        List<Reservation> expired = new ArrayList<>();
        for (Reservation r : new ArrayList<>(byBoard.values())) {
            if (r.isExpired(currentTick)) {
                unindex(r);
                expired.add(r);
            }
        }
        return expired;
    }

    /** Compact list of reserved boards and paired clocks in a dimension for client sync. */
    public synchronized List<ReservedSpotView> snapshotForDimension(String dimensionId) {
        List<ReservedSpotView> out = new ArrayList<>();
        for (Reservation r : byBoard.values()) {
            if (!r.boardKey().dimensionId().equals(dimensionId)) continue;
            out.add(new ReservedSpotView(
                    r.boardKey().toBlockPos(),
                    false,
                    r.gameId(),
                    r.matchId() != null ? r.matchId() : r.ownerId(),
                    r.kind().name(),
                    r.actorIds()
            ));
            if (r.pairedClockKey() != null && r.pairedClockKey().dimensionId().equals(dimensionId)) {
                out.add(new ReservedSpotView(
                        r.pairedClockKey().toBlockPos(),
                        true,
                        r.gameId(),
                        r.matchId() != null ? r.matchId() : r.ownerId(),
                        r.kind().name(),
                        r.actorIds()
                ));
            }
        }
        return out;
    }

    public record ReservedSpotView(BlockPos pos, boolean isClock, String gameId, UUID matchId, String kind,
                                   Set<UUID> actorIds) {}

    private void index(Reservation r) {
        byBoard.put(r.boardKey(), r);
        ownerToBoard.put(r.ownerId(), r.boardKey());
        if (r.pairedClockKey() != null) {
            clockToBoard.put(r.pairedClockKey(), r.boardKey());
        }
        if (r.matchId() != null) {
            matchToBoard.put(r.matchId(), r.boardKey());
        }
        if (r.activityId() != null) {
            activityToBoard.put(r.activityId(), r.boardKey());
        }
        for (UUID actor : r.actorIds()) {
            actorToBoard.put(actor, r.boardKey());
        }
    }

    private void unindex(Reservation r) {
        byBoard.remove(r.boardKey());
        ownerToBoard.remove(r.ownerId(), r.boardKey());
        if (r.pairedClockKey() != null) {
            clockToBoard.remove(r.pairedClockKey(), r.boardKey());
        }
        if (r.matchId() != null) {
            matchToBoard.remove(r.matchId(), r.boardKey());
        }
        if (r.activityId() != null) {
            activityToBoard.remove(r.activityId(), r.boardKey());
        }
        for (UUID actor : r.actorIds()) {
            actorToBoard.remove(actor, r.boardKey());
        }
    }
}
