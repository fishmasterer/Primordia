package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.events.HerdWeatherRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Downpour (brief L, event 5), the herd's side of the weather: in rain a wild herd member goes under cover (trees, an
 * overhang) and young huddle by a grown one; in a storm, a strike within 32 blocks sends it bolting the other way.
 * Falling stars send herds for cover too.
 */
public final class HerdWeatherGoal extends Goal {
    /** Creatures a strike sent running: from where, and until when. */
    private static final ServerScoped<Map<UUID, Object[]>> BOLTED = ServerScoped.of(HashMap::new); // memory-only: a few seconds of running

    private final CreatureEntity c;
    @Nullable private Vec3 to;
    private boolean bolting;
    private int repath;

    public HerdWeatherGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof LightningBolt bolt) struck(level, bolt.position());
        });
    }

    /** Every wild herd member within range of a strike bolts from it. */
    static void struck(ServerLevel level, Vec3 at) {
        int r = HerdWeatherRules.BOLT_RANGE;
        long until = level.getGameTime() + FoodChain.PANIC_TICKS;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at, at).inflate(r), HerdWeatherGoal::herd))
            if (c.distanceToSqr(at) <= r * r) BOLTED.get().put(c.getUUID(), new Object[]{at, until});
    }

    /** A wild herd animal of the land: not a pack, tribe or event creature, not a boss. */
    static boolean herd(CreatureEntity c) {
        return c.isAlive() && !c.isTame() && c.groupOwner().isEmpty() && !c.isAquatic() && !c.isApex() && !c.isGiant()
                && !WildEventDirector.isEventCreature(c);
    }

    @Nullable
    private Vec3 boltedFrom() {
        Object[] b = BOLTED.get().get(c.getUUID());
        if (b == null) return null;
        if (c.level().getGameTime() > (long) b[1]) {
            BOLTED.get().remove(c.getUUID());
            return null;
        }
        return (Vec3) b[0];
    }

    private boolean wantsCover() {
        BlockPos head = c.blockPosition().above((int) Math.ceil(c.getBbHeight()));
        return HerdWeatherRules.wantsCover(c.level().isRaining(), c.level().canSeeSky(head), WildEventDirector.coverNear(c.level(), c.blockPosition()));
    }

    @Override
    public boolean canUse() {
        if (c.level().isClientSide || !herd(c) || c.getTarget() != null || c.isDowned()) return false;
        Vec3 from = boltedFrom();
        if (from != null) {
            bolting = true;
            to = DefaultRandomPos.getPosAway(c, 16, 7, from);
            return to != null;
        }
        bolting = false;
        if (c.getRandom().nextInt(HerdWeatherRules.COVER_ODDS) != 0 || !wantsCover()) return false;
        to = c.isBaby() ? huddle() : null;
        if (to == null) to = cover();
        return to != null;
    }

    /** A grown member of its own herd to press up against. */
    @Nullable
    private Vec3 huddle() {
        String species = dev.primordia.neoforge.social.Social.species(c);
        CreatureEntity best = null;
        for (CreatureEntity o : c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(12),
                o -> o != c && !o.isBaby() && herd(o) && dev.primordia.neoforge.social.Social.species(o).equals(species)))
            if (best == null || o.distanceToSqr(c) < best.distanceToSqr(c)) best = o;
        return best == null ? null : best.position();
    }

    /** Somewhere close with something overhead. */
    @Nullable
    private Vec3 cover() {
        int r = HerdWeatherRules.COVER_RANGE;
        BlockPos at = c.blockPosition();
        for (int i = 0; i < 20; i++) {
            BlockPos p = at.offset(c.getRandom().nextInt(r * 2 + 1) - r, c.getRandom().nextInt(5) - 2, c.getRandom().nextInt(r * 2 + 1) - r);
            if (!c.level().canSeeSky(p) && c.level().getBlockState(p).isAir() && c.level().getBlockState(p.above()).isAir()
                    && c.level().getBlockState(p.below()).isFaceSturdy(c.level(), p.below(), net.minecraft.core.Direction.UP))
                return Vec3.atBottomCenterOf(p);
        }
        return null;
    }

    @Override
    public void start() {
        repath = 0;
        if (to != null) c.getNavigation().moveTo(to.x, to.y, to.z, bolting ? FoodChain.FLEE_SPEED : 1.1);
    }

    @Override
    public boolean canContinueToUse() {
        if (c.getTarget() != null || to == null) return false;
        if (bolting) return boltedFrom() != null;
        if (c.isBaby() && c.position().distanceToSqr(to) <= HerdWeatherRules.HUDDLE * HerdWeatherRules.HUDDLE) return false;
        return !c.getNavigation().isDone() && wantsCover();
    }

    @Override
    public void tick() {
        if (bolting && --repath <= 0 && c.getNavigation().isDone()) {
            repath = 10;
            Vec3 from = boltedFrom();
            Vec3 away = from == null ? null : DefaultRandomPos.getPosAway(c, 16, 7, from);
            if (away != null) c.getNavigation().moveTo(away.x, away.y, away.z, FoodChain.FLEE_SPEED);
        }
    }

    @Override
    public void stop() {
        c.getNavigation().stop();
        to = null;
    }
}
