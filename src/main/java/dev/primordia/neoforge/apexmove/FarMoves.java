package dev.primordia.neoforge.apexmove;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.form.EarthClod;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The moves of the desert's, the snowy land's and the jungle's apexes ({@link ApexPowers}): Clamp and Sting, Snow Ramp and Boulder, Vine and Drop. */
public final class FarMoves {
    private FarMoves() {}

    static boolean use(ServerPlayer p, ApexMove m) {
        return switch (m) {
            case CLAMP -> Clamped.take(p);
            case SNOW_RAMP -> ramp(p);
            case VINE -> vine(p);
            case STING -> {
                LivingEntity e = FightingMoves.aimed(p, ApexMove.STING_REACH);
                if (e == null) yield ApexPowers.refuse(p, "no_foe", (int) ApexMove.STING_REACH);
                ApexPowers.begin(new Sting(p, e), 24);
                ApexPowers.cry(p, PrimordiaSounds.APEX_DUNE_STING.get(), 1.4f, 1);
                yield true;
            }
            case BOULDER -> {
                ApexPowers.begin(new Boulder(p), 20);
                ApexPowers.cry(p, PrimordiaSounds.APEX_COLOSSUS_HURL.get(), 1.4f, 1);
                yield true;
            }
            case DROP -> {
                LivingEntity e = FightingMoves.aimed(p, ApexMove.DROP_FAR);
                if (e == null) yield ApexPowers.refuse(p, "no_foe", (int) ApexMove.DROP_FAR);
                if (!p.onGround()) yield ApexPowers.refuse(p, "from_ground");
                ApexPowers.begin(new Drop(p, e), ApexMove.DROP_TICKS + 14);
                ApexPowers.cry(p, PrimordiaSounds.APEX_STALKER_DROP.get(), 1.4f, 1);
                yield true;
            }
            default -> false;
        };
    }

    /** Whether they could put a block of their own there. */
    private static boolean room(ServerPlayer p, BlockPos b) {
        ServerLevel level = p.serverLevel();
        return level.isInWorldBounds(b) && level.getBlockState(b).isAir() && HelpfulMoves.may(p, b) && Claims.may(p, level.dimension(), b, ClaimAction.PLACE);
    }

    private static BlockHitResult seen(ServerPlayer p, double far) {
        Vec3 eye = p.getEyePosition();
        return p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }

    // ---- Dunesting Tyrant: Sting (Clamp is in Clamped) ------------------------------------------------------------------------

    private static final class Sting extends ApexPowers.Run {
        private final LivingEntity e;

        Sting(ServerPlayer p, LivingEntity e) {
            super(p, ApexMove.STING);
            this.e = e;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (!e.isAlive() || e.level() != level) return false;
            if (age < 9) return true;
            if (e.distanceTo(p) > ApexMove.STING_REACH + 2 + (e.getBbWidth() + p.getBbWidth()) / 2) return false; // it got away
            boolean great = ApexPowers.great(e), apex = e instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.isApex();
            ApexPowers.show(level, ApexFx.BURST, e.position(), 1.2);
            if (!ApexPowers.land(p, e, great && !apex ? ApexPowers.blow(p, e, ApexMove.STING_GREAT, ApexMove.STING_GREAT_TIMES) : ApexPowers.blow(p, e, ApexMove.STING_DAMAGE, ApexMove.STING_TIMES)) || !e.isAlive()) return false;
            if (great) ApexPowers.shake(e);
            else if (ApexPowers.control(e)) ApexPowers.down(e, ApexMove.STING_DOWN);
            return false;
        }
    }

    // ---- Frostmane Colossus: Snow Ramp and Boulder ------------------------------------------------------------------------------

    private record Piece(BlockPos at, boolean half) {}

    private static boolean ramp(ServerPlayer p) {
        if (!p.onGround()) return ApexPowers.refuse(p, "from_ground");
        ServerLevel level = p.serverLevel();
        BlockHitResult hit = seen(p, ApexMove.SNOW_FAR);
        if (hit.getType() != HitResult.Type.BLOCK) return ApexPowers.refuse(p, "no_end", (int) ApexMove.SNOW_FAR);
        BlockPos end = hit.getBlockPos();
        for (int up = 0; up < 4 && !level.getBlockState(end.above()).getCollisionShape(level, end.above()).isEmpty(); up++) end = end.above(); // up to where one can stand
        double top = end.getY() + level.getBlockState(end).getCollisionShape(level, end).max(Direction.Axis.Y), rise = top - p.getY();
        Vec3 way = Vec3.atBottomCenterOf(end).subtract(p.position()).multiply(1, 0, 1);
        double far = way.length();
        if (far < 2) return ApexPowers.refuse(p, "no_end", (int) ApexMove.SNOW_FAR);
        if (Math.abs(rise) > far * ApexMove.SNOW_STEEP) return ApexPowers.refuse(p, "too_steep");
        way = way.scale(1 / far);
        Vec3 side = new Vec3(-way.z, 0, way.x);
        java.util.Map<Long, Integer> tops = new java.util.LinkedHashMap<>(); // halves above the ground they stand on, by column, in the order they are reached
        int feet = net.minecraft.util.Mth.floor(p.getY());
        for (double on = 0.5; on < far; on += 0.5) for (double off = -1; off <= 1; off += 0.5) {
            Vec3 at = p.position().add(way.scale(on)).add(side.scale(off));
            tops.putIfAbsent(new BlockPos(net.minecraft.util.Mth.floor(at.x), 0, net.minecraft.util.Mth.floor(at.z)).asLong(), ApexMove.snowTop(p.getY() - feet, rise, on / far));
        }
        List<Piece> pieces = new ArrayList<>();
        boolean kept = false;
        for (var t : tops.entrySet()) {
            BlockPos c = BlockPos.of(t.getKey());
            int halves = t.getValue();
            BlockPos b = new BlockPos(c.getX(), feet + Math.floorDiv(halves - 1, 2), c.getZ());
            if (!level.getBlockState(b).isAir()) continue; // the ground is that high already
            if (!room(p, b)) kept = true;
            else pieces.add(new Piece(b, Math.floorMod(halves, 2) == 1));
        }
        if (pieces.isEmpty()) return ApexPowers.refuse(p, kept ? "no_land" : "no_end", (int) ApexMove.SNOW_FAR);
        ApexPowers.begin(new Ramp(p, pieces), 26);
        ApexPowers.cry(p, PrimordiaSounds.APEX_COLOSSUS_AVALANCHE.get(), 1.2f, 1.2f);
        return true;
    }

    /** It grows away from them. */
    private static final class Ramp extends ApexPowers.Run {
        private final List<Piece> pieces;
        private int laid;

        Ramp(ServerPlayer p, List<Piece> pieces) {
            super(p, ApexMove.SNOW_RAMP);
            this.pieces = pieces;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 4) return true;
            BlockPos last = null;
            for (int i = 0; i < ApexMove.SNOW_EACH_TICK && laid < pieces.size(); i++) {
                Piece q = pieces.get(laid++);
                BlockState s = Primordia.MELTING_SNOW.get().defaultBlockState().setValue(MeltingSnowBlock.HALF, q.half);
                if (!room(p, q.at) || !level.getEntitiesOfClass(LivingEntity.class, new AABB(q.at).deflate(0.05), e -> e != p).isEmpty()) continue; // nobody is walled in
                level.setBlock(q.at, s, Block.UPDATE_ALL);
                last = q.at;
            }
            if (last != null && age % 2 == 0) level.playSound(null, last, SoundEvents.SNOW_PLACE, SoundSource.BLOCKS, 1, 0.8f);
            return laid < pieces.size();
        }
    }

    private static final class Boulder extends ApexPowers.Run {
        Boulder(ServerPlayer p) { super(p, ApexMove.BOULDER); }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 5) return true;
            LivingEntity e = FightingMoves.aimed(p, ApexMove.BOULDER_FAR);
            EarthClod.throwMove(p, e != null ? e.position() : seen(p, ApexMove.BOULDER_FAR).getLocation());
            return false;
        }
    }

    /** Their ice comes down: it breaks nothing, and whoever is near is frozen stiff. */
    public static void shatter(ServerPlayer p, ServerLevel level, Vec3 at) {
        ApexPowers.show(level, ApexFx.WAVE, Dye.ICE, at, 0.5, ApexMove.BOULDER_ROUND, 6, 0, 0, 0.8);
        level.playSound(null, at.x, at.y, at.z, PrimordiaSounds.APEX_COLOSSUS_BOULDER.get(), SoundSource.PLAYERS, 1.2f, 1);
        double r = ApexMove.BOULDER_ROUND;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r + 1), e -> ApexPowers.foe(p, e, true))) {
            if (e.position().subtract(at).horizontalDistance() - e.getBbWidth() / 2 > r || !FightingMoves.strikes(p, e, ApexMove.BOULDER_DAMAGE, ApexMove.BOULDER_TIMES)) continue;
            ApexPowers.down(e, ApexMove.BOULDER_FREEZES);
            e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze() + ApexMove.BOULDER_FREEZES));
        }
    }

    // ---- Vinefang Stalker: Vine and Drop ------------------------------------------------------------------------------------------

    private static boolean vine(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockHitResult hit = seen(p, ApexMove.VINE_FAR);
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() == Direction.DOWN) return ApexPowers.refuse(p, "no_ledge", (int) ApexMove.VINE_FAR);
        BlockPos wall = hit.getBlockPos();
        Direction out = hit.getDirection();
        if (out == Direction.UP) { // they see over the ledge: back to its edge
            Vec3 back = p.position().subtract(Vec3.atCenterOf(wall));
            out = Direction.getNearest(back.x, 0, back.z);
            for (int i = 0; i < 6 && !open(level, wall.relative(out)); i++) wall = wall.relative(out);
        }
        while (!open(level, wall.above()) && wall.getY() < p.getY() + ApexMove.VINE_FAR) wall = wall.above();
        if (!open(level, wall.above()) || !open(level, wall.above(2))) return ApexPowers.refuse(p, "no_ledge", (int) ApexMove.VINE_FAR);
        List<BlockPos> up = new ArrayList<>();
        BlockPos b = wall.above().relative(out);
        for (int i = 0; i <= ApexMove.VINE_LONG && open(level, b); i++, b = b.below()) if (level.getBlockState(b).isAir()) {
            if (!room(p, b)) return ApexPowers.refuse(p, "no_land");
            up.add(b);
        }
        if (up.size() < 3) return ApexPowers.refuse(p, "no_ledge", (int) ApexMove.VINE_FAR);
        if (open(level, b)) return ApexPowers.refuse(p, "too_high", ApexMove.VINE_LONG);
        ApexPowers.begin(new Vine(p, up), 26);
        ApexPowers.cry(p, PrimordiaSounds.APEX_STALKER_SNARE.get(), 1.2f, 1.1f);
        return true;
    }

    private static boolean open(ServerLevel level, BlockPos b) { return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getFluidState(b).isEmpty(); }

    /** It lets itself down from the ledge. */
    private static final class Vine extends ApexPowers.Run {
        private final List<BlockPos> up;
        private int hung;

        Vine(ServerPlayer p, List<BlockPos> up) {
            super(p, ApexMove.VINE);
            this.up = up;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 4) return true;
            for (int i = 0; i < 2 && hung < up.size(); i++) {
                BlockPos b = up.get(hung++);
                if (!room(p, b)) continue;
                level.setBlock(b, Primordia.CLIMBING_VINE.get().defaultBlockState(), Block.UPDATE_ALL);
                level.playSound(null, b, SoundEvents.VINE_PLACE, SoundSource.BLOCKS, 0.8f, 1);
            }
            return hung < up.size();
        }
    }

    /** Up, and down on it: their own game moves them, so it is told every tick. */
    private static final class Drop extends ApexPowers.Run {
        private final LivingEntity e;
        private final Vec3 from;
        private Vec3 to, was;
        private int stuck;

        Drop(ServerPlayer p, LivingEntity e) {
            super(p, ApexMove.DROP);
            this.e = e;
            from = was = p.position();
            to = e.position();
        }

        @Override
        boolean tick(ServerLevel level) {
            p.fallDistance = 0;
            if (e.isAlive() && e.level() == level && age < ApexMove.DROP_TICKS / 2 && e.distanceToSqr(from) < Math.pow(ApexMove.DROP_FAR + 4, 2)) to = e.position(); // it can still step aside
            if (age >= ApexMove.DROP_TICKS || age > 5 && p.onGround() && stuck > 2) {
                land(level);
                return false;
            }
            stuck = p.position().distanceToSqr(was) < 0.01 ? stuck + 1 : 0;
            was = p.position();
            double t = (age + 1.0) / ApexMove.DROP_TICKS;
            Vec3 next = from.lerp(to, t).add(0, ApexMove.DROP_HIGH * 4 * t * (1 - t), 0), step = next.subtract(p.position());
            if (step.length() > 3) step = step.normalize().scale(3);
            p.setDeltaMovement(step);
            p.hurtMarked = true;
            return true;
        }

        private void land(ServerLevel level) {
            p.setDeltaMovement(0, -0.4, 0);
            p.hurtMarked = true;
            Vec3 at = p.position();
            ApexPowers.show(level, ApexFx.BURST, at, 1.4);
            ApexPowers.show(level, ApexFx.LEAF_BURST, Dye.LEAF, at, 1.4);
            double r = ApexMove.DROP_ROUND + p.getBbWidth() / 2;
            for (LivingEntity x : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, 1.5, r), x -> x == e ? ApexPowers.foe(p, x, false) : ApexPowers.foe(p, x, true)))
                if (x.position().subtract(at).horizontalDistance() - x.getBbWidth() / 2 <= r && FightingMoves.strikes(p, x, ApexMove.DROP_DAMAGE, ApexMove.DROP_TIMES)) ApexPowers.down(x, ApexMove.DROP_DOWN);
        }

        @Override
        void end() { p.fallDistance = 0; }
    }
}
