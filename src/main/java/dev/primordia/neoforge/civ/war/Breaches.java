package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A breach: the stretch of a city's wall beside the gate nearest the camp that falls once the camp's catapults have worn the walls away
 * (docs/sieges.md). It is a way in like an open gate. What stood there is kept with the siege, block by block, and is put back as the siege
 * ends, so nothing of a city is ever lost.
 */
final class Breaches {
    private Breaches() {}

    /** How far out the heap of rubble before a breach may reach, how deep it may go, and how high the wall is cleared. */
    private static final int HEAP = 10, DEEP = 8, HIGH = 16;
    /** Sets a block for everybody to see and nothing more: no neighbour changes for it and nothing is dropped. */
    private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** A breach: the gate it is by, its middle on the wall ring at the city's ground, and what stood there before. */
    record Breach(SiegeRules.Gate gate, BlockPos middle, Map<BlockPos, BlockState> before) {
        /** The ground so many blocks outside its middle, or inside for less than 0. */
        Vec3 face(int out) {
            return Vec3.atBottomCenterOf(middle.offset(gate.dx * out, 1, gate.dz * out));
        }
    }

    // ---- saved with the siege --------------------------------------------------------------------------------------

    static CompoundTag save(Breach b) {
        CompoundTag t = new CompoundTag();
        t.putString("Gate", b.gate().name());
        t.put("Middle", NbtUtils.writeBlockPos(b.middle()));
        List<BlockState> kinds = b.before().values().stream().distinct().toList();
        ListTag states = new ListTag();
        for (BlockState s : kinds) states.add(NbtUtils.writeBlockState(s));
        t.put("States", states);
        t.putLongArray("At", b.before().keySet().stream().mapToLong(BlockPos::asLong).toArray());
        t.putIntArray("Was", b.before().values().stream().mapToInt(kinds::indexOf).toArray());
        return t;
    }

    static Optional<Breach> load(CompoundTag t, HolderGetter<Block> blocks) {
        Optional<BlockPos> middle = NbtUtils.readBlockPos(t, "Middle");
        SiegeRules.Gate gate = java.util.Arrays.stream(SiegeRules.Gate.values()).filter(g -> g.name().equals(t.getString("Gate"))).findFirst().orElse(null);
        if (middle.isEmpty() || gate == null) {
            dev.primordia.neoforge.save.SaveBackups.skipped("primordia_sieges");
            return Optional.empty();
        }
        List<BlockState> kinds = new ArrayList<>();
        for (Tag s : t.getList("States", Tag.TAG_COMPOUND)) kinds.add(NbtUtils.readBlockState(blocks, (CompoundTag) s));
        long[] at = t.getLongArray("At");
        int[] was = t.getIntArray("Was");
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(at.length, was.length); i++) if (was[i] >= 0 && was[i] < kinds.size()) before.put(BlockPos.of(at[i]), kinds.get(was[i]));
        return Optional.of(new Breach(gate, middle.get(), before));
    }

    // ---- the wall falls and stands again ---------------------------------------------------------------------------

    /** Opens the breach of a siege whose walls are gone, once its land is there, and the second on the gate's other side once they took half as much again. Returns whether it did. */
    static boolean open(MinecraftServer server, ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        boolean second = s.breach != null;
        if (s.breach2 != null || s.walls < 1 || second && s.more < 1 || !g.walled()) return false;
        SiegeRules.Gate gate = second ? s.breach.gate() : Blockade.gate(s, g);
        // On the side of the gate that the camp is nearer to.
        int side = (second ? -1 : 1) * ((gate.dx == 0 ? s.banner.getX() - g.middle().getX() : s.banner.getZ() - g.middle().getZ()) < 0 ? -1 : 1);
        int[] o = g.line().breach(gate, side);
        BlockPos middle = new BlockPos(g.x() + o[0], g.y(), g.z() + o[1]);
        if (second && middle.equals(s.breach.middle())) { // the camp was moved: the other one is still on the other side
            o = g.line().breach(gate, -side);
            middle = new BlockPos(g.x() + o[0], g.y(), g.z() + o[1]);
        }
        int reach = AssaultRules.BREACH_HALF + HEAP;
        if (!level.hasChunksAt(middle.offset(-reach, 0, -reach), middle.offset(reach, 0, reach))) return false;
        boolean stone = g.wall() == RivalCityLayout.Wall.STONE;
        Map<BlockPos, BlockState> after = new LinkedHashMap<>();
        for (int along = -AssaultRules.BREACH_HALF; along <= AssaultRules.BREACH_HALF; along++) for (int out = 0; out <= HEAP; out++) {
            BlockPos ground = middle.offset(gate.dx * out + (gate.dx == 0 ? along : 0), 0, gate.dz * out + (gate.dz == 0 ? along : 0));
            int heap = AssaultRules.rubble(out, along);
            if (out <= 2) for (int y = heap + 1; y <= HIGH; y++) change(level, after, ground.above(y), Blocks.AIR.defaultBlockState());
            // The heap, as far down as the ground before the wall lies lower than the city's: over a ditch or down a slope.
            if (heap > 0 || out == 0) continue;
            for (int y = heap; y > heap - DEEP; y--) {
                BlockPos at = ground.above(y);
                BlockState there = level.getBlockState(at);
                if (!there.canBeReplaced() && !there.getCollisionShape(level, at).isEmpty()) break;
                change(level, after, at, (stone ? Blocks.COBBLESTONE : Blocks.COARSE_DIRT).defaultBlockState());
            }
        }
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos at : after.keySet()) before.put(at, level.getBlockState(at));
        Breach made = new Breach(gate, middle, before);
        if (second) s.breach2 = made; else s.breach = made;
        // On the disk before the first block goes: whatever happens to the server, the siege knows what stood there.
        Sieges.Data.get(server).setDirty();
        server.overworld().getDataStorage().save();
        after.forEach((at, now) -> level.setBlock(at, now, QUIETLY));
        level.playSound(null, middle, PrimordiaSounds.RAM_HIT.get(), SoundSource.BLOCKS, 5, 0.4f);
        Vec3 at = made.face(1);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (stone ? Blocks.STONE_BRICKS : Blocks.OAK_LOG).defaultBlockState()), at.x, at.y + 2, at.z, 200, 1.8, 2, 1.8, 0.2);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 1, at.z, 40, 2, 1.5, 2, 0.02);
        return true;
    }

    private static void change(ServerLevel level, Map<BlockPos, BlockState> after, BlockPos at, BlockState to) {
        BlockState there = level.getBlockState(at);
        if (there == to || there.hasBlockEntity() || there.getDestroySpeed(level, at) < 0) return;
        after.put(at.immutable(), to);
    }

    /** The wall stands again as it did, and whoever was in the gap is put down outside it. The land is loaded for it if it isn't. */
    static void mend(MinecraftServer server, Sieges.Siege s) {
        mend(server, s, s.breach2);
        mend(server, s, s.breach);
        s.breach = s.breach2 = null;
        s.more = 0;
    }

    private static void mend(MinecraftServer server, Sieges.Siege s, Breach b) {
        if (b == null) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level == null) return;
        b.before().forEach((at, was) -> {
            // The ground is locked while a siege is on, but Creative and other mods may have put something in the gap: that is dropped, with all it holds.
            BlockState now = level.getBlockState(at);
            if (!now.isAir() && !now.equals(was) && !now.is(Blocks.COBBLESTONE) && !now.is(Blocks.COARSE_DIRT)) level.destroyBlock(at, true);
            level.setBlock(at, was, QUIETLY);
        });
        Sieges.Data.get(server).setDirty();
        BlockPos out = CityGuards.ground(level, b.face(HEAP));
        AABB gap = new AABB(b.middle()).inflate(AssaultRules.BREACH_HALF + HEAP, HIGH, AssaultRules.BREACH_HALF + HEAP);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, gap, e -> !e.isSpectator() && !level.noCollision(e, e.getBoundingBox().deflate(0.05))
                && BlockPos.betweenClosedStream(e.getBoundingBox()).anyMatch(b.before()::containsKey))) e.teleportTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
    }
}
