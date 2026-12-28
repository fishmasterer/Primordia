package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Ground;
import dev.primordia.core.battle.Works;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The defences standing on one battlefield, and whose they are (docs/battlefields.md, "Defences"). How many a player has lying there is also
 * kept on them ({@link FieldTrip}), so that a server that stops in the middle of a battle costs nobody any.
 */
final class LaidDefences {
    /** How laying one went. */
    enum Answer { LAID, ZONE, MOST, ROOM, NEAR }

    /**
     * @param by  who gets it back, or null for nobody
     * @param was what stood there before
     */
    private record Laid(@Nullable UUID by, Map<BlockPos, BlockState> was) {}

    interface Heights {
        int top(int x, int z);
    }

    private final FieldLevel level;
    private final int middle;
    private final FieldSize size;
    private final Ground ground;
    private final Heights heights;
    private final Map<FieldWork, Laid> all = new LinkedHashMap<>();

    LaidDefences(FieldLevel level, int middle, FieldSize size, Ground ground, Heights heights) {
        this.level = level;
        this.middle = middle;
        this.size = size;
        this.ground = ground;
        this.heights = heights;
    }

    /** All that stand. */
    List<FieldWork> all() {
        return List.copyOf(all.keySet());
    }

    int count(FieldSide side) {
        return (int) all.keySet().stream().filter(w -> w.side() == side).count();
    }

    private BlockPos at(FieldWork w, int part) {
        return new BlockPos(middle + w.x(part), heights.top(w.x(part), w.z(part)), w.z(part));
    }

    /** Stands one there if there is room. */
    boolean put(FieldWork w, @Nullable UUID by) {
        if (!Works.stands(ground, w)) return false;
        Map<BlockPos, BlockState> was = new LinkedHashMap<>();
        for (int i = 0; i < FieldWork.LONG; i++) {
            BlockPos at = at(w, i);
            BlockState there = level.getBlockState(at);
            if (!there.canBeReplaced() || !there.getFluidState().isEmpty() || !level.getBlockState(at.below()).isSolid()) return false;
            if (w.kind() == FieldWork.Kind.BARRICADE && !level.getEntitiesOfClass(LivingEntity.class, new AABB(at), e -> !e.isSpectator()).isEmpty()) return false;
            if (there.getBlock() instanceof DoublePlantBlock) was.put(at.above(), level.getBlockState(at.above())); // it goes whole, and comes back whole
            was.put(at, there);
        }
        level.mark(() -> {
            was.keySet().forEach(at -> set(at, Blocks.AIR.defaultBlockState()));
            for (int i = 0; i < FieldWork.LONG; i++) set(at(w, i), FieldDefences.state(w, i));
        });
        all.put(w, new Laid(by, was));
        return true;
    }

    private void set(BlockPos at, BlockState s) {
        level.setBlock(at, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Takes one off the field. Its owner, or null. */
    @Nullable
    private UUID remove(FieldWork w) {
        Laid l = all.remove(w);
        level.mark(() -> l.was.forEach(this::set));
        return l.by;
    }

    /** A player lays the one they hold, its middle at a block and across the way they look. */
    Answer lay(ServerPlayer p, FieldSide side, ItemStack held, FieldWork.Kind kind, BlockPos at) {
        FieldWork w = new FieldWork(kind, side, at.getX() - middle, at.getZ(), FieldWork.way(p.getYRot()));
        if (!w.inZone(size)) return Answer.ZONE;
        if (count(side) >= FieldWork.most(size)) return Answer.MOST;
        if (kind == FieldWork.Kind.BARRICADE && crowds(p, w)) return Answer.NEAR;
        boolean free = p.hasInfiniteMaterials();
        if (!put(w, free ? null : p.getUUID())) return Answer.ROOM;
        if (!free) {
            held.shrink(1);
            FieldTrip.lies(p, kind, 1);
        }
        level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1, 0.8f);
        return Answer.LAID;
    }

    /** Blocks a barricade is kept from other players, so that nobody is walled in by their own side. */
    private static final double KEPT = 2;

    private boolean crowds(ServerPlayer by, FieldWork w) {
        for (int i = 0; i < FieldWork.LONG; i++)
            if (!level.getEntitiesOfClass(Player.class, new AABB(at(w, i)).inflate(KEPT), o -> o != by && !o.isSpectator()).isEmpty()) return true;
        return false;
    }

    /** A player takes up the one of their side that stands at a block, and whoever laid it has it back. False if there is none. */
    boolean takeUp(ServerPlayer p, FieldSide side, BlockPos at) {
        for (FieldWork w : all()) if (w.side() == side) for (int i = 0; i < FieldWork.LONG; i++) if (at(w, i).equals(at)) {
            UUID by = remove(w);
            back(p.server, by, w.kind());
            level.playSound(null, at, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1, 0.9f);
            return true;
        }
        return false;
    }

    private static void back(MinecraftServer server, @Nullable UUID by, FieldWork.Kind kind) {
        ServerPlayer owner = by == null ? null : server.getPlayerList().getPlayer(by);
        if (owner == null) return;
        FieldTrip.lies(owner, kind, -1);
        FieldGuard.giveBack(owner, FieldDefences.stack(kind, 1));
    }

    /** One has stopped all it can. */
    void broke(MinecraftServer server, FieldWork w) {
        if (!all.containsKey(w)) return;
        for (int i = 0; i < FieldWork.LONG; i++) level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, at(w, i), Block.getId(FieldDefences.state(w, i)));
        UUID by = remove(w);
        ServerPlayer owner = by == null ? null : server.getPlayerList().getPlayer(by);
        if (owner != null) FieldTrip.lies(owner, w.kind(), -1);
    }

    /** Somebody leaves: with what they laid before the horn, without it after. */
    void left(ServerPlayer p, boolean before) {
        for (FieldWork w : all()) {
            Laid l = all.get(w);
            if (!p.getUUID().equals(l.by)) continue;
            if (before) back(p.server, remove(w), w.kind());
            else {
                FieldTrip.lies(p, w.kind(), -1);
                all.put(w, new Laid(null, l.was));
            }
        }
    }

    /** It is decided, or can't go on: what still stands goes back to whoever laid it, but not to the beaten. They stay to be seen. */
    void settle(MinecraftServer server, @Nullable FieldSide beaten) {
        Map<UUID, Integer> n = new LinkedHashMap<>();
        for (FieldWork w : all()) {
            Laid l = all.get(w);
            ServerPlayer owner = l.by == null ? null : server.getPlayerList().getPlayer(l.by);
            all.put(w, new Laid(null, l.was));
            if (owner == null) continue;
            if (w.side() == beaten) FieldTrip.lies(owner, w.kind(), -1);
            else {
                back(server, l.by, w.kind());
                n.merge(l.by, 1, Integer::sum);
            }
        }
        n.forEach((id, many) -> Notify.bar(server.getPlayerList().getPlayer(id), Notify.Tone.NOTE, "civ.battlefield.defences.back", many));
    }
}
