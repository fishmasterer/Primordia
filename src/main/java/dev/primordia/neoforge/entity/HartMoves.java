package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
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
                double reach = MoveRules.shape(Kind.TOSS).reach();
                for (int i = -1; i <= 1; i++) ApexShow.once(boss, ApexFx.SLASH, Dye.GOLD, boss.position(), boss.combat().lockedYaw() + 28 * i, boss.getBbWidth() / 2 + reach, -35, 105, 90, boss.getBbHeight() * 0.35, i == 0 ? 1 : 0.6);
                Vec3 horns = boss.position().add(ahead().scale(boss.getBbWidth() / 2 + 1));
                ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), horns, 1.3);
                ApexShow.once(boss, ApexFx.LEAF_BURST, Dye.RED_LEAF, horns.add(0, 1.2, 0), 1.6);
                boss.playSound(PrimordiaSounds.APEX_HART_TOSS.get(), 2, 1);
                boss.combat().strikeDone();
            }
            case ROOT_ROWS -> {
                rows = 0;
                from = boss.position();
                way = ahead();
                for (int i = 0; i < gaps.length; i++) gaps[i] = (2 * boss.getRandom().nextDouble() - 1) * ApexMoves.ROW_GAP_OUT;
                boss.playSound(PrimordiaSounds.APEX_HART_ROOTS.get(), 2, 1);
            }
            case LEAF_FALL -> {
                leaves = 0;
                boss.playSound(PrimordiaSounds.APEX_HART_LEAVES.get(), 2, 1);
            }
            case OLD_GROWTH -> {
                plant();
                boss.playSound(PrimordiaSounds.APEX_HART_ROOTS.get(), 2.5f, 0.75f);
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
                for (int i = 0; i < ApexMoves.ROWS; i++) cracks(i, 0, 0);
            }
            case LEAF_FALL -> {
                ApexShow.lasts(boss, 5, ApexFx.LEAF_RING, Dye.RED_LEAF, boss.position(), inner(), 0.6);
                ApexShow.lasts(boss, 6, ApexFx.LEAF_RING, Dye.RED_LEAF, boss.position(), outer(), 1.4);
                ApexShow.lasts(boss, 7, ApexFx.REACH, ApexShow.ground(boss), boss.position(), outer(), 0, 0, inner());
            }
            case OLD_GROWTH -> ApexShow.lasts(boss, 5, ApexFx.MOTES, Dye.GREEN, boss.position(), boss.getBbWidth() / 2 + 1.5, 2.6);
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

    private double yaw() { return Math.toDegrees(Math.atan2(-way.x, way.z)); }

    /** The ground cracks where row {@code i} will come up, but not in its gap if that is known yet. */
    private void cracks(int i, double gap, double wide) { ApexShow.lasts(boss, i, ApexFx.ROW_CRACKS, Dye.ROOT, from.add(way.scale(out(i))), yaw(), ApexMoves.ROW_HALF_LONG, gap, wide); }

    private void rise(ServerLevel level) {
        rows++;
        for (int i = 0; i < ApexMoves.ROWS; i++) {
            int at = ApexMoves.ROW_WARNS + i * ApexMoves.ROW_EVERY_TICKS;
            if (rows < at && rows % 3 == 1) cracks(i, gaps[i], ApexMoves.ROW_GAP);
            if (rows != at) continue;
            double out = out(i), gap = gaps[i];
            Vec3 middle = from.add(way.scale(out));
            ApexShow.once(boss, ApexFx.ROOT_ROW, Dye.ROOT, middle, yaw(), ApexMoves.ROW_HALF_LONG, gap, ApexMoves.ROW_GAP);
            ApexHits.land(boss, Kind.ROOT_ROWS, new AABB(middle, middle).inflate(ApexMoves.ROW_HALF_LONG + 1, 1.2, ApexMoves.ROW_HALF_LONG + 1), from, e -> {
                Vec3 d = e.position().subtract(from);
                double along = d.x * way.x + d.z * way.z, side = d.z * way.x - d.x * way.z, half = e.getBbWidth() / 2;
                return Math.abs(along - out) <= ApexMoves.ROW_HALF_WIDE + half && Math.abs(side) <= ApexMoves.ROW_HALF_LONG + half
                        && Math.abs(side - gap) > ApexMoves.ROW_GAP / 2 - half && !behindTrunk(level, e);
            });
            level.playSound(null, middle.x, middle.y, middle.z, PrimordiaSounds.APEX_HART_ROOTS.get(), boss.getSoundSource(), 1.5f, 1.1f);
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

    private void fall(ServerLevel level) {
        leaves++;
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        double in = inner(), out = outer();
        if (leaves % 3 == 1) {
            ApexShow.lasts(boss, 7, ApexFx.REACH, ApexShow.ground(boss), boss.position(), out, 0, 0, in);
            ApexShow.lasts(boss, 8, ApexFx.LEAF_STORM, Dye.RED_LEAF, boss.position(), in, out);
        }
        if (leaves % ApexMoves.LEAF_EVERY_TICKS != 0) return;
        ApexShow.once(boss, ApexFx.LEAF_CUTS, Dye.GOLD, boss.position(), in, out);
        ApexHits.land(boss, Kind.LEAF_FALL, boss.getBoundingBox().inflate(ApexMoves.LEAF_REACH + 1, 1, ApexMoves.LEAF_REACH + 1), boss.position(), e -> {
            double far = Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ());
            return far >= in && far - e.getBbWidth() / 2 <= out;
        });
        boss.playSound(PrimordiaSounds.APEX_HART_LEAVES.get(), 1.5f, 1);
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
            ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(level, Vec3.atBottomCenterOf(p)), Vec3.atBottomCenterOf(p), 0.8);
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
            if (grown % 3 == 1) {
                Vec3 to = boss.position().add(0, boss.getBbHeight() * 0.6, 0).subtract(at).add(0, -0.6, 0);
                dev.primordia.neoforge.network.ApexFxPayload.show(level, ApexFx.STREAM, Dye.GREEN, (int) p.asLong(), at.add(0, 0.6, 0), to.x, to.y, to.z);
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
        ApexShow.once(boss, ApexFx.LEAF_BURST, Dye.LEAF, Vec3.atCenterOf(p), 0.9);
        level.playSound(null, p, net.minecraft.sounds.SoundEvents.GRASS_BREAK, boss.getSoundSource(), 1, 0.9f);
    }

    /** Where those that still stand are. */
    List<BlockPos> saplings() { return List.copyOf(saplings); }
}
