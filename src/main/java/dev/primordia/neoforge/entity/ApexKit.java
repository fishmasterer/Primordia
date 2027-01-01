package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the moves only one apex has (rules in {@link ApexMoves}). {@link PartMoves} winds them up like any other
 * and hands the strike over here. Not saved.
 */
public final class ApexKit {
    /** Blocks above its feet the furrow's line is checked: it runs over a single step and stops at anything taller. */
    private static final double FURROW_OVER = 1.5;

    private final CreatureEntity boss;
    /** How far the furrow has run past its tusks, or negative for none; where it started and how far the way is clear. */
    private double furrow = -1, clear;
    private Vec3 from = Vec3.ZERO;
    /** Whom it has passed. */
    private final Set<LivingEntity> ploughed = new HashSet<>();
    private final StalkerMoves stalker;
    private final ColossusMoves colossus;
    private final RibwalkerMoves ribwalker;
    private final StillwardenMoves stillwarden;
    private final UndertowMoves undertow;
    private final CinderbackMoves cinderback;
    private final OldRimeMoves oldRime;
    private final GloamjawMoves gloamjaw;
    private final HighwingMoves highwing;
    private final KeeperMoves keeper;
    private final DunestingMoves dunesting;
    private final HartMoves hart;
    private final MireMoves mire;
    private final ElderMoves elder;
    private final ReapMoves reap;
    private final BellowMoves bellow;
    private final SunMoves sun;
    private final WreckMoves wreck;
    private final ScreeMoves scree;

    ApexKit(CreatureEntity boss) {
        this.boss = boss;
        stalker = new StalkerMoves(boss);
        colossus = new ColossusMoves(boss);
        ribwalker = new RibwalkerMoves(boss);
        stillwarden = new StillwardenMoves(boss);
        undertow = new UndertowMoves(boss);
        cinderback = new CinderbackMoves(boss);
        oldRime = new OldRimeMoves(boss);
        gloamjaw = new GloamjawMoves(boss);
        highwing = new HighwingMoves(boss);
        keeper = new KeeperMoves(boss);
        dunesting = new DunestingMoves(boss);
        hart = new HartMoves(boss);
        mire = new MireMoves(boss);
        elder = new ElderMoves(boss);
        reap = new ReapMoves(boss);
        bellow = new BellowMoves(boss);
        sun = new SunMoves(boss);
        wreck = new WreckMoves(boss);
        scree = new ScreeMoves(boss);
    }

    /** Whether a blaze at this spot dazzles {@code e}: near enough, looking its way, and nothing between them. */
    public static boolean dazzles(ServerLevel level, LivingEntity e, Vec3 blaze) { return SunMoves.dazzles(level, e, blaze); }

    public static void register() { HartMoves.register(); }

    /** Runs the strike of {@code k} if that is one of these. */
    boolean strikes(Kind k) {
        switch (k) {
            case FURROW -> {
                furrow = 0;
                from = boss.position();
                clear = clearWay();
                ploughed.clear();
                double tusks = boss.getBbWidth() / 2;
                ApexShow.once(boss, ApexFx.FURROW, ApexShow.ground(boss), from, boss.combat().lockedYaw(), tusks, tusks + Math.max(0.1, clear), ApexMoves.FURROW_SPEED);
                boss.playSound(PrimordiaSounds.APEX_RAVAGER_GORE.get(), 2, 1);
            }
            case DUST_KICK -> {
                ApexShow.once(boss, ApexFx.CLOUD, ApexShow.ground(boss), boss.position(), ApexMoves.DUST_RADIUS, ApexMoves.DUST_TICKS);
                boss.playSound(PrimordiaSounds.APEX_RAVAGER_KICK.get(), 2, 1);
                boss.combat().strikeDone();
            }
            default -> {
                return stalker.strikes(k) || colossus.strikes(k) || ribwalker.strikes(k) || stillwarden.strikes(k) || undertow.strikes(k)
                        || cinderback.strikes(k) || oldRime.strikes(k) || gloamjaw.strikes(k) || highwing.strikes(k) || keeper.strikes(k)
                        || dunesting.strikes(k) || hart.strikes(k) || mire.strikes(k) || reap.strikes(k) || bellow.strikes(k) || sun.strikes(k)
                        || wreck.strikes(k) || scree.strikes(k) || elder.strikes(k);
            }
        }
        return true;
    }

    /** Every server tick. */
    void tick() {
        if (!(boss.level() instanceof ServerLevel level)) return;
        BodyBlock.tick(boss);
        CombatState combat = boss.combat();
        if (furrow >= 0) {
            if (combat.phase() == Phase.STRIKE && combat.kind() == Kind.FURROW) plough(level);
            else furrow = -1; // knocked down meanwhile
        }
        stalker.tick(level);
        colossus.tick(level);
        ribwalker.tick(level);
        stillwarden.tick(level);
        undertow.tick(level);
        cinderback.tick(level);
        oldRime.tick(level);
        gloamjaw.tick(level);
        highwing.tick(level);
        keeper.tick(level);
        dunesting.tick(level);
        hart.tick(level);
        mire.tick(level);
        elder.tick(level);
        reap.tick(level);
        bellow.tick();
        sun.tick(level);
        wreck.tick(level);
        scree.tick(level);
        if (combat.phase() == Phase.TELL && boss.tickCount % 3 == 0) tellMarks(combat.kind());
    }

    /** It lost {@code amount} of its health to {@code source}. */
    void hurt(DamageSource source, float amount) {
        stalker.hurt(source);
        colossus.hurt(source, amount);
        undertow.hurt(source, amount);
        gloamjaw.hurt(source);
        mire.hurt(source, amount);
    }

    /** It bounds to new ground in its arena, or has landed: the Screeback goes as a ball. */
    void carried(boolean on) {
        if (boss.phase().signature() == dev.primordia.core.companion.BossPhases.Signature.LANDSLIDE) scree.carried(on);
    }

    /** It has died or left the world. */
    void gone() { hart.gone(); }

    /** A player hit the ground cover shown here. */
    void uproot(net.minecraft.core.BlockPos at) { hart.uproot(at); }

    /** Where the saplings that heal it stand. */
    public java.util.List<net.minecraft.core.BlockPos> saplings() { return hart.saplings(); }

    /** How many of its bubbles drift about. */
    public int bubbles() { return mire.bubbles(); }

    /** Whether the ground under it is loose enough for it to dive into. */
    boolean digs() { return dunesting.digs(); }

    /** Whether what comes from here only hits its great claw. */
    boolean shut(@org.jetbrains.annotations.Nullable Vec3 from) { return from != null && wreck.shut(from); }

    /** Whether this side of it is soft for now: it is out of its shell, or there are gaps in it. */
    boolean soft(MoveRules.Zone zone) { return wreck.bare() || scree.gaps() && zone != MoveRules.Zone.FRONT; }

    /** How many of its barrels roll about. */
    public int barrels() { return wreck.barrels(); }

    /** Where it left its shell, or null while it has it on. */
    public @org.jetbrains.annotations.Nullable Vec3 shell() { return wreck.shell(); }

    /** Whether it is under the ground now. */
    public boolean buried() { return dunesting.buried(); }

    /** Whether a Burrowing Giant stays above ground for now. */
    public boolean keptAbove() { return dunesting.kept(); }

    /** It has struck someone. */
    void struck() { dunesting.struck(); }

    /** One of its blows has thrown someone. */
    void threw(LivingEntity e, Kind k) { dunesting.threw(e, k); }

    /** Whether shots slide off it. */
    boolean shrouded() { return ribwalker.shrouded(); }

    /** The ice it threw came back at it. */
    public void ownIce(DamageSource source) { colossus.ownIce(source); }

    // ---- the furrow -----------------------------------------------------------------------------------------

    private Vec3 ahead(double blocks) {
        double yaw = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(yaw) * blocks, 0, Math.cos(yaw) * blocks);
    }

    /** How far past its tusks the furrow can run before a wall stops it. */
    private double clearWay() {
        double body = boss.getBbWidth() / 2;
        Vec3 eye = boss.position().add(0, FURROW_OVER, 0);
        var hit = boss.level().clip(new ClipContext(eye, eye.add(ahead(body + ApexMoves.FURROW_REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.MISS ? ApexMoves.FURROW_REACH : Math.max(0, hit.getLocation().distanceTo(eye) - body);
    }

    private void plough(ServerLevel level) {
        furrow = Math.min(furrow + ApexMoves.FURROW_SPEED, clear);
        double front = boss.getBbWidth() / 2 + furrow;
        // It passes each of them once, whether they slipped it or not.
        boss.partMoves().area(Kind.FURROW, e -> e.position().subtract(from).horizontalDistance() - e.getBbWidth() / 2 > front || !ploughed.add(e));
        Vec3 at = from.add(ahead(front));
        if (boss.tickCount % 3 == 0) level.playSound(null, at.x, at.y, at.z, PrimordiaSounds.STOMP.get(), boss.getSoundSource(), 0.4f, 1.5f);
        if (furrow < clear) return;
        furrow = -1;
        boss.combat().strikeDone();
    }

    // ---- warnings -------------------------------------------------------------------------------------------

    /** Marks on the ground where the move will land. */
    private void tellMarks(Kind k) {
        double body = boss.getBbWidth() / 2;
        Dye ground = ApexShow.ground(boss);
        if (k == Kind.FURROW) {
            ApexShow.lasts(boss, 0, ApexFx.CRACK, ground, boss.position(), boss.combat().lockedYaw(), body + 0.3, body + clearWay(), 1.1);
            if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, ground, boss.position().add(ahead(body)), 0.7);
        } else if (k == Kind.WHIRL || k == Kind.SNARE) {
            ApexShow.lasts(boss, 0, ApexFx.REACH, ground, boss.position(), body + MoveRules.shape(k).reach(), 0, 0, 0);
        } else if (k == Kind.DUST_KICK && boss.tickCount % 6 == 0) {
            ApexShow.once(boss, ApexFx.BURST, ground, boss.position().add(ahead(-body)), 0.9);
        }
    }

    // ---- rockfall -------------------------------------------------------------------------------------------

    /**
     * It ran head first into something along ({@code fx}, {@code fz}). A whole pillar of its own lair loses its top layer,
     * which comes down beside it. Blocks are moved and never made, only in its ring, and never on claimed land.
     */
    void crashed(double fx, double fz) {
        if (boss.phase().signature() != BossPhases.Signature.CHARGES || !boss.isApex() || !(boss.level() instanceof ServerLevel level)) return;
        BlockPos middle = boss.bossUnstick().ring().centre();
        if (middle == null || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        double x = boss.getX() + fx * (boss.getBbWidth() / 2 + 0.5), z = boss.getZ() + fz * (boss.getBbWidth() / 2 + 0.5);
        for (int[] p : ArenaRules.PILLARS) {
            BlockPos low = middle.offset(p[0], 0, p[1]);
            if (new AABB(low).expandTowards(1, 0, 1).inflate(1).contains(x, low.getY() + 0.5, z)) {
                topple(level, low);
                return;
            }
        }
    }

    private void topple(ServerLevel level, BlockPos low) {
        BlockState stone = level.getBlockState(low);
        if (!whole(level, low, stone)) return;
        for (int side = 0; side < ApexMoves.SIDES; side++) {
            int[][] heap = ApexMoves.rubble(side);
            if (!lies(level, low, heap)) continue;
            for (int i = 0; i < heap.length; i++) {
                level.setBlockAndUpdate(low.offset(i % 2, ArenaRules.PILLAR_HEIGHT - 1, i / 2), Blocks.AIR.defaultBlockState());
                BlockPos at = low.offset(heap[i][0], heap[i][1], heap[i][2]);
                level.setBlockAndUpdate(at, stone);
                ApexShow.once(boss, ApexFx.BURST, Dye.CLAY, Vec3.atBottomCenterOf(at), 1.3);
            }
            level.playSound(null, low, PrimordiaSounds.STOMP.get(), boss.getSoundSource(), 1.2f, 0.6f);
            return;
        }
    }

    /** Whether the pillar still stands as it was built: a player may have mined it or put something in it. */
    private static boolean whole(ServerLevel level, BlockPos low, BlockState stone) {
        if (!stone.is(Blocks.RED_TERRACOTTA) || Claims.ownerAt(level.getServer(), level.dimension(), low).isPresent()) return false;
        for (BlockPos p : BlockPos.betweenClosed(low, low.offset(1, ArenaRules.PILLAR_HEIGHT - 1, 1))) if (level.getBlockState(p) != stone) return false;
        return true;
    }

    /** Whether the heap has room and firm ground, with nobody under it. */
    private static boolean lies(ServerLevel level, BlockPos low, int[][] heap) {
        for (int[] h : heap) {
            BlockPos at = low.offset(h[0], h[1], h[2]);
            if (!level.getBlockState(at).canBeReplaced() || !level.getFluidState(at).isEmpty() || Claims.ownerAt(level.getServer(), level.dimension(), at).isPresent()) return false;
            if (h[1] == 0 && !level.getBlockState(at.below()).isCollisionShapeFullBlock(level, at.below())) return false;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) return false;
        }
        return true;
    }
}
