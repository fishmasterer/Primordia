package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: the Rootcrown Hart's own moves ({@link ApexMoves}): it tosses whoever stands before it, sends rows of roots
 * out ahead, lets cutting leaves fall round it, and plants saplings that heal it. The saplings are only shown to players:
 * no block is laid. Not saved.
 */
final class HartMoves {
    private static final BlockParticleOption LEAVES = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RED_TERRACOTTA.defaultBlockState());
    private static final BlockParticleOption ROOTS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MANGROVE_ROOTS.defaultBlockState());
    private static final BlockState SAPLING = Blocks.OAK_SAPLING.defaultBlockState();
    /** Blocks over its feet the roots' way is checked: a trunk stops them. */
    private static final double OVER = 1.3;
    /** How far off a sapling is seen, blocks. */
    private static final double SEEN = 64;

    private final CreatureEntity boss;
    /** Ticks since its hoof came down, or negative; from where, which way, and where each row has its gap. */
    private int rows = -1;
    private Vec3 from = Vec3.ZERO, way = Vec3.ZERO;
    private final double[] gaps = new double[ApexMoves.ROWS];
    /** Ticks the leaves have fallen, or negative. */
    private int leaves = -1;
    /** Its saplings, and how long they have stood. */
    private final List<BlockPos> saplings = new ArrayList<>();
    private int grown;

    HartMoves(CreatureEntity boss) { this.boss = boss; }

    /** A player hits a sapling that is only there for them to see. */
    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || !level.getBlockState(e.getPos()).isAir()) return;
            for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(e.getPos()).inflate(SEEN / 2), CreatureEntity::isApex)) c.brain().kit().uproot(e.getPos());
        });
    }

    boolean strikes(Kind k) {
        switch (k) {
            case TOSS -> {
                boss.partMoves().area(Kind.TOSS);
                boss.playSound(PrimordiaSounds.SWING.get(), 1.4f, 0.6f);
                boss.combat().strikeDone();
            }
            case ROOT_ROWS -> {
                rows = 0;
                from = boss.position();
                way = ahead();
                for (int i = 0; i < gaps.length; i++) gaps[i] = (2 * boss.getRandom().nextDouble() - 1) * ApexMoves.ROW_GAP_OUT;
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.7f);
            }
            case LEAF_FALL -> {
                leaves = 0;
                boss.playSound(PrimordiaSounds.SWING.get(), 1.4f, 1.4f);
            }
            case OLD_GROWTH -> {
                plant();
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.4f);
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (rows >= 0) {
            if (now == Kind.ROOT_ROWS) rise(level);
            else rows = -1;
        }
        if (leaves >= 0) {
            if (now == Kind.LEAF_FALL) fall(level);
            else leaves = -1;
        }
        if (!saplings.isEmpty()) grow(level);
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case ROOT_ROWS -> {
                from = boss.position();
                way = ahead();
                for (int i = 0; i < ApexMoves.ROWS; i++) row(level, i, Double.NaN, 1.5, 1);
            }
            case LEAF_FALL -> {
                ring(level, inner(), 16);
                ring(level, outer(), 36);
            }
            case OLD_GROWTH -> level.sendParticles(ParticleTypes.HAPPY_VILLAGER, boss.getX(), boss.getY() + 0.3, boss.getZ(), 10, 1.5, 0.2, 1.5, 0);
            default -> {}
        }
    }

    /** It is gone, and so are its saplings. */
    void gone() {
        if (boss.level() instanceof ServerLevel level) for (BlockPos p : List.copyOf(saplings)) uproot(level, p);
    }

    private Vec3 ahead() {
        double a = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    // ---- the roots ------------------------------------------------------------------------------------------

    /** How far out row {@code i} comes up, from the middle of its body. */
    private double out(int i) { return boss.getBbWidth() / 2 + ApexMoves.ROW_FIRST + i * ApexMoves.ROW_APART; }

    /** Bits of root along one row, but not in its gap if that is known yet. */
    private void row(ServerLevel level, int i, double gap, double every, int n) {
        Vec3 middle = from.add(way.scale(out(i)));
        for (double s = -ApexMoves.ROW_HALF_LONG; s <= ApexMoves.ROW_HALF_LONG; s += every) {
            if (Math.abs(s - gap) < ApexMoves.ROW_GAP / 2) continue; // never true for one not known yet
            level.sendParticles(ROOTS, middle.x - way.z * s, middle.y + 0.15, middle.z + way.x * s, n, 0.1, n > 3 ? 0.5 : 0.03, 0.1, 0.02);
        }
    }

    private void rise(ServerLevel level) {
        rows++;
        for (int i = 0; i < ApexMoves.ROWS; i++) {
            int at = ApexMoves.ROW_WARNS + i * ApexMoves.ROW_EVERY_TICKS;
            if (rows < at && rows % 2 == 0) row(level, i, gaps[i], 0.6, 1);
            if (rows != at) continue;
            row(level, i, gaps[i], 0.4, 8);
            double out = out(i), gap = gaps[i];
            Vec3 middle = from.add(way.scale(out));
            ApexHits.land(boss, Kind.ROOT_ROWS, new AABB(middle, middle).inflate(ApexMoves.ROW_HALF_LONG + 1, 1.2, ApexMoves.ROW_HALF_LONG + 1), from, e -> {
                Vec3 d = e.position().subtract(from);
                double along = d.x * way.x + d.z * way.z, side = d.z * way.x - d.x * way.z, half = e.getBbWidth() / 2;
                return Math.abs(along - out) <= ApexMoves.ROW_HALF_WIDE + half && Math.abs(side) <= ApexMoves.ROW_HALF_LONG + half
                        && Math.abs(side - gap) > ApexMoves.ROW_GAP / 2 - half && !behindTrunk(level, e);
            });
            level.playSound(null, middle.x, middle.y, middle.z, PrimordiaSounds.STOMP.get(), boss.getSoundSource(), 0.8f, 1.3f);
        }
        if (rows < ApexMoves.ROW_WARNS + (ApexMoves.ROWS - 1) * ApexMoves.ROW_EVERY_TICKS) return;
        rows = -1;
        boss.combat().strikeDone();
    }

    private boolean behindTrunk(ServerLevel level, LivingEntity e) {
        return level.clip(new ClipContext(from.add(0, OVER, 0), e.position().add(0, OVER, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() != HitResult.Type.MISS;
    }

    // ---- the leaves -----------------------------------------------------------------------------------------

    /** The leaves fall between these two circles round it: under its chin there are none. */
    private double inner() { return boss.getBbWidth() / 2 + ApexMoves.LEAF_FROM; }

    private double outer() { return boss.getBbWidth() / 2 + ApexMoves.LEAF_REACH; }

    private void ring(ServerLevel level, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            level.sendParticles(LEAVES, boss.getX() + Math.cos(a) * r, boss.getY() + 0.1, boss.getZ() + Math.sin(a) * r, 1, 0.03, 0, 0.03, 0);
        }
    }

    private void fall(ServerLevel level) {
        leaves++;
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        double in = inner(), out = outer();
        for (int i = 0; i < 16; i++) {
            double a = boss.getRandom().nextDouble() * 2 * Math.PI, r = Math.sqrt(in * in + boss.getRandom().nextDouble() * (out * out - in * in));
            level.sendParticles(LEAVES, boss.getX() + Math.cos(a) * r, boss.getY() + 0.3 + 2.5 * boss.getRandom().nextDouble(), boss.getZ() + Math.sin(a) * r, 1, 0.1, 0.1, 0.1, 0.05);
        }
        if (leaves % ApexMoves.LEAF_EVERY_TICKS != 0) return;
        ring(level, in, 16);
        ApexHits.land(boss, Kind.LEAF_FALL, boss.getBoundingBox().inflate(ApexMoves.LEAF_REACH + 1, 1, ApexMoves.LEAF_REACH + 1), boss.position(), e -> {
            double far = Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ());
            return far >= in && far - e.getBbWidth() / 2 <= out;
        });
        boss.playSound(PrimordiaSounds.HIT_SWIPE.get(), 0.7f, 1.5f);
        if (leaves < ApexMoves.LEAF_CUTS * ApexMoves.LEAF_EVERY_TICKS) return;
        leaves = -1;
        boss.combat().strikeDone();
    }

    // ---- the saplings ---------------------------------------------------------------------------------------

    /** Evenly round it, wherever there is room for one. */
    private void plant() {
        if (!(boss.level() instanceof ServerLevel level)) return;
        gone();
        grown = 0;
        double turn = boss.getRandom().nextDouble() * 2 * Math.PI, far = boss.getBbWidth() / 2 + ApexMoves.SAPLING_ROUND;
        for (int i = 0; i < ApexMoves.SAPLINGS; i++) {
            double a = turn + i * 2 * Math.PI / ApexMoves.SAPLINGS;
            Vec3 at = boss.bossUnstick().ring().inside(boss.position().add(Math.cos(a) * far, 0.5, Math.sin(a) * far), 1);
            BlockPos p = BlockPos.containing(StalkerMoves.ground(level, at).add(0, 0.1, 0));
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below()) || saplings.contains(p)) continue;
            saplings.add(p);
            show(level, p, SAPLING);
        }
    }

    private static void show(ServerLevel level, BlockPos p, BlockState as) {
        for (ServerPlayer player : level.players()) if (player.blockPosition().closerThan(p, SEEN)) player.connection.send(new ClientboundBlockUpdatePacket(p, as));
    }

    private void grow(ServerLevel level) {
        grown++;
        for (BlockPos p : List.copyOf(saplings)) {
            Vec3 at = Vec3.atBottomCenterOf(p);
            boolean trodden = !level.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(0.4, 0.2, 0.4), e -> boss.partMoves().isFoe(e) && !Evade.slips(e)).isEmpty();
            if (trodden || grown >= ApexMoves.SAPLING_TICKS || !boss.recovery().fighting() || !level.getBlockState(p).isAir()) {
                uproot(level, p);
                continue;
            }
            if (grown % 20 == 1) show(level, p, SAPLING); // for whoever has just come near, or hit at one and missed
            if (grown % 4 == 0) {
                Vec3 to = boss.position().add(0, boss.getBbHeight() * 0.6, 0).subtract(at);
                double u = (grown % 20) / 20.0;
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x + to.x * u, at.y + 0.5 + to.y * u, at.z + to.z * u, 2, 0.1, 0.1, 0.1, 0);
            }
        }
        if (grown % ApexMoves.SAPLING_HEALS_EVERY == 0 && !saplings.isEmpty()) boss.heal((float) (boss.getMaxHealth() * ApexMoves.SAPLING_HEALS * saplings.size()));
    }

    /** Pulls up the sapling standing here, if it is one of its own. */
    void uproot(BlockPos p) {
        if (saplings.contains(p) && boss.level() instanceof ServerLevel level) uproot(level, p);
    }

    private void uproot(ServerLevel level, BlockPos p) {
        saplings.remove(p);
        show(level, p, level.isLoaded(p) ? level.getBlockState(p) : Blocks.AIR.defaultBlockState()); // its land may be unloading
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, SAPLING), p.getX() + 0.5, p.getY() + 0.4, p.getZ() + 0.5, 14, 0.2, 0.2, 0.2, 0.05);
        level.playSound(null, p, net.minecraft.sounds.SoundEvents.GRASS_BREAK, boss.getSoundSource(), 1, 0.9f);
    }

    /** Where those that still stand are. */
    List<BlockPos> saplings() { return List.copyOf(saplings); }
}
