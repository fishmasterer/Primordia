package dev.primordia.neoforge.wild;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.DeepLife;
import dev.primordia.core.wild.DeepLife.Way;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** The kinds of life in the caves in the world (rules in {@link DeepLife}): what they eat, where they hide and what they hear. */
public final class DeepLives {
    private DeepLives() {}

    /** The floors of the gardens in the caves. */
    private static final TagKey<Block> FLOORS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "cave_garden_floors"));

    /** What one of them has on its mind. Memory-only, as the food chain's is. */
    public static final class State {
        @Nullable BlockPos meal, next, tried;
        long bitesAt, looksAt, walksTill, heardAt;

        /** It would eat now (tests). */
        public void starve() { bitesAt = looksAt = 0; }

        /** The garden its herd is on the way to, if it leads one. */
        @Nullable public BlockPos next() { return next; }
    }

    /** How it lives, if it is a free one of the caves. */
    public static Way way(CreatureEntity c) {
        return c.wildMark() == null || !HerdRhythmGoal.livesFree(c) ? Way.NONE : DeepLife.of(c.wildMark().niche);
    }

    /** Twice a second for each wild creature. */
    static void tick(CreatureEntity c) {
        Way way = way(c);
        if (way == Way.DIG) shy(c);
        if (way == Way.LISTEN) listen(c);
        if (DeepLife.hangs(way) && !c.isHanging() && c.isNoGravity() && !dev.primordia.neoforge.wild.spawn.RoofGoal.busy(c)) c.setNoGravity(false); // it was saved up there
    }

    // ---- hearing ---------------------------------------------------------------------------------------------------

    /** Whether a blind hunter hears a player now. */
    public static boolean hears(CreatureEntity c, Player p) {
        boolean moving = p instanceof ServerPlayer s ? s.getKnownMovement().horizontalDistanceSqr() > 1e-4 : p.getDeltaMovement().horizontalDistanceSqr() > 1e-4;
        return DeepLife.hears(moving, p.isSprinting(), p.isCrouching(), c.distanceTo(p));
    }

    /** It goes to where it heard somebody, and loses whoever keeps still. */
    private static void listen(CreatureEntity c) {
        State s = c.foodChain().deep;
        long now = c.level().getGameTime();
        if (c.getTarget() instanceof Player p) {
            if (s.heardAt == 0 || hears(c, p) || c.distanceTo(p) <= DeepLife.TOUCH) s.heardAt = now;
            else if (now - s.heardAt >= DeepLife.FORGETS) {
                s.heardAt = 0;
                c.setTarget(null);
                c.setLastHurtByMob(null);
                c.getNavigation().stop();
            }
            return;
        }
        s.heardAt = 0;
        if (c.isAsleep() || !HerdRhythmGoal.applies(c)) return;
        for (Player p : c.level().players())
            if (!p.isCreative() && !p.isSpectator() && c.wantsAsPrey(p) && hears(c, p)) {
                c.getNavigation().moveTo(p.getX(), p.getY(), p.getZ(), 0.9);
                return;
            }
    }

    // ---- light -----------------------------------------------------------------------------------------------------

    /** Whether a player gives themselves away in a cave: a body that glows, or a light close by. */
    public static boolean lit(Player p) {
        return p.level() instanceof ServerLevel level && SpawnProbe.inCave(level, p.blockPosition())
                && (Forms.has(p, Abilities.GLOW) || level.getBrightness(LightLayer.BLOCK, p.blockPosition()) >= DeepLife.LIT);
    }

    // ---- eating ----------------------------------------------------------------------------------------------------

    /** What one of a foraging herd does about its next meal. False to wander about as others do. */
    public static boolean forage(CreatureEntity c, @Nullable CreatureEntity lead) {
        Way way = way(c);
        if (way != Way.GRAZE && way != Way.DIG || !(c.level() instanceof ServerLevel level)) return false;
        State s = c.foodChain().deep;
        long now = level.getGameTime();
        if (s.next != null) return walk(c, s, now);
        if (now < s.bitesAt) return false;
        if (s.meal == null || !eatable(level, way, s.meal)) {
            if (now < s.looksAt) return false;
            s.looksAt = now + 40;
            s.meal = near(level, way, c.blockPosition());
            if (s.meal == null) {
                s.looksAt = now + DeepLife.LOOKS_EVERY;
                if (way != Way.GRAZE || lead != null && lead != c) return false; // the herd goes where its leader does
                s.next = garden(level, c.blockPosition(), s.tried);
                s.walksTill = now + DeepLife.WALKS;
                return s.next != null;
            }
        }
        Vec3 at = Vec3.atBottomCenterOf(way == Way.GRAZE ? s.meal.above() : s.meal);
        if (c.position().distanceToSqr(at) > Math.pow(1.3 + c.getBbWidth() / 2, 2)) {
            if (c.getNavigation().isDone() && !c.getNavigation().moveTo(at.x, at.y, at.z, 0.7)) s.meal = null;
            return true;
        }
        c.getNavigation().stop();
        c.getLookControl().setLookAt(at);
        c.playEat();
        if (way == Way.GRAZE) CaveMeals.graze(level, s.meal);
        else {
            level.levelEvent(2001, s.meal, Block.getId(level.getBlockState(s.meal)));
            level.playSound(null, s.meal, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 0.8f, 0.8f);
            CaveMeals.GrubNest.open(level, s.meal);
        }
        FoodChains.feed(c, dev.primordia.core.wild.FoodChain.SATED_TICKS);
        s.meal = null;
        int every = way == Way.GRAZE ? DeepLife.BITE_EVERY : DeepLife.DIGS_EVERY;
        s.bitesAt = now + every / 2 + c.getRandom().nextInt(every);
        return true;
    }

    /** The leader on its way to the next garden. */
    private static boolean walk(CreatureEntity c, State s, long now) {
        if (c.blockPosition().distSqr(s.next) <= DeepLife.BITE_WITHIN * DeepLife.BITE_WITHIN / 2.0) {
            s.next = s.tried = null;
            s.looksAt = 0;
        } else if (now >= s.walksTill) { // no way there
            s.tried = s.next;
            s.next = null;
        } else if (c.getNavigation().isDone()) c.getNavigation().moveTo(s.next.getX() + 0.5, s.next.getY() + 1, s.next.getZ() + 0.5, 0.9);
        return true;
    }

    private static boolean eatable(ServerLevel level, Way way, BlockPos p) {
        if (way == Way.GRAZE) return CaveMeals.garden(level, p);
        var b = level.getBlockState(p);
        return b.is(CaveMeals.GRUB_NEST.get()) && CaveMeals.GrubNest.full(b) && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && Claims.ownerAt(level.getServer(), level.dimension(), p).isEmpty();
    }

    @Nullable
    private static BlockPos near(ServerLevel level, Way way, BlockPos at) {
        return BlockPos.findClosestMatch(at, way == Way.GRAZE ? DeepLife.BITE_WITHIN : DeepLife.DIGS_WITHIN, 4, p -> level.isLoaded(p) && eatable(level, way, p)).map(BlockPos::immutable).orElse(null);
    }

    /** The nearest garden further off that has something left on it, in land that is loaded. {@code not}: one it couldn't get to. */
    @Nullable
    public static BlockPos garden(ServerLevel level, BlockPos at, @Nullable BlockPos not) {
        BlockPos best = null;
        double far = DeepLife.NEXT_WITHIN * DeepLife.NEXT_WITHIN;
        int r = DeepLife.NEXT_WITHIN / 16;
        for (int cx = (at.getX() >> 4) - r; cx <= (at.getX() >> 4) + r; cx++) for (int cz = (at.getZ() >> 4) - r; cz <= (at.getZ() >> 4) + r; cz++) {
            var chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (int cy = Math.max(level.getMinSection(), (at.getY() >> 4) - 1); cy <= Math.min(level.getMaxSection() - 1, (at.getY() >> 4) + 1); cy++) {
                var part = chunk.getSection(level.getSectionIndexFromSectionY(cy));
                if (part.hasOnlyAir() || !part.maybeHas(b -> b.is(FLOORS))) continue; // most have none, and say so at once
                BlockPos from = SectionPos.of(cx, cy, cz).origin();
                for (int i = 0; i < 4096; i++) {
                    int x = i & 15, y = i >> 8, z = i >> 4 & 15;
                    if (!part.getBlockState(x, y, z).is(FLOORS)) continue;
                    BlockPos p = from.offset(x, y, z);
                    double d = p.distSqr(at);
                    if (d < far && (not == null || p.distSqr(not) > 100) && CaveMeals.garden(level, p)) {
                        far = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    // ---- hiding ----------------------------------------------------------------------------------------------------

    /** Diggers keep away from players as plant-eaters do, and make for a crack. */
    private static void shy(CreatureEntity c) {
        if (c.getTarget() != null || c.impress().active()) return;
        for (ServerPlayer p : ((ServerLevel) c.level()).players())
            if (c.level() == p.level() && c.shiesFrom(p) && c.getSensing().hasLineOfSight(p)) {
                FoodChains.spook(c, p);
                return;
            }
    }

    /** A crack in the rock: a floor with room for something small and walls on three sides, or a roof right over it. */
    public static boolean crack(ServerLevel level, BlockPos p) {
        if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getFluidState(p).isEmpty()
                || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return false;
        int walls = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(p.relative(d)).isSolidRender(level, p.relative(d))) walls++;
        return walls == 3 || walls < 4 && walls > 0 && level.getBlockState(p.above()).isSolidRender(level, p.above());
    }

    /** The nearest crack that isn't by whoever it runs from, or null. */
    @Nullable
    static BlockPos hide(CreatureEntity c, Vec3 from) {
        ServerLevel level = (ServerLevel) c.level();
        return BlockPos.findClosestMatch(c.blockPosition(), DeepLife.HIDES_WITHIN, 3, p -> crack(level, p) && level.noCollision(c, c.getDimensions(c.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(p)).deflate(0.02))
                && from.distanceToSqr(Vec3.atBottomCenterOf(p)) > c.position().distanceToSqr(Vec3.atBottomCenterOf(p))).map(BlockPos::immutable).orElse(null);
    }
}
