package dev.primordia.neoforge.vanilla;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.MonsterSight;
import dev.primordia.core.wild.MonsterSight.Eyes;
import dev.primordia.core.wild.MonsterSight.Meeting;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.EnderManAngerEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Minecraft's monsters read the body a player has ({@code docs/monsters.md}): they notice it from nearer or further, hold
 * back from one that is too much for them alone, and keep off what frightens their kind. The rules and numbers are in
 * {@link MonsterSight}. Only what a monster decides about an evolved player it can see changes, and with the
 * {@code monstersReadBodies} setting off nothing does.
 */
public final class MonsterReads {
    private MonsterReads() {}

    private static final ResourceLocation LOOKS_FURTHER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "body_noticed");

    /** What one monster thinks of the players it met. */
    private static final class Mind {
        private final Map<UUID, Meeting> met = new HashMap<>();
        @Nullable private UUID flaredBy;
        private long flaredUntil, flareRests;

        private Meeting meeting(ServerPlayer p, long now) {
            met.values().removeIf(x -> x.over(now));
            return met.computeIfAbsent(p.getUUID(), k -> new Meeting(now));
        }

        private boolean turnedBy(ServerPlayer p, long now) { return now < flaredUntil && p.getUUID().equals(flaredBy); }
    }

    /** By monster. */
    private static final ServerScoped<Map<UUID, Mind>> MINDS = ServerScoped.of(HashMap::new); // memory-only: an encounter lasts seconds, and a monster that leaves its level is forgotten

    private static Mind mind(Mob m) { return MINDS.get().computeIfAbsent(m.getUUID(), k -> new Mind()); }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(MonsterReads::visibility);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MonsterReads::targets);
        NeoForge.EVENT_BUS.addListener(MonsterReads::joins);
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent e) -> { if (e.getEntity() instanceof Enemy && !e.getLevel().isClientSide()) MINDS.get().remove(e.getEntity().getUUID()); });
        NeoForge.EVENT_BUS.addListener(MonsterReads::hurt);
        NeoForge.EVENT_BUS.addListener((EnderManAngerEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && reads(e.getEntity(), p) && Forms.has(p, Abilities.LIDDED_EYES)) e.setCanceled(true);
        });
    }

    // ---- who reads whom --------------------------------------------------------------------------------------------

    public static boolean on() { return PrimordiaConfig.get(PrimordiaConfig.MONSTERS_READ_BODIES); }

    private static String id(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    /** Whether this monster reads this player's body now. Pillagers don't: they are a people, and go by {@link PillagerPeople}. */
    public static boolean reads(@Nullable Entity looker, ServerPlayer p) {
        return looker instanceof Mob m && m instanceof Enemy && on() && readable(p) && !PillagerPeople.isOne(m)
                && MonsterSight.reads(id(m), m.getType().is(Tags.EntityTypes.BOSSES), m instanceof Raider r && r.hasActiveRaid());
    }

    /** Whether there is a body to read: a grown creature's, up and about, in a world with something to fear. */
    private static boolean readable(ServerPlayer p) {
        return Forms.isEvolved(p) && !Stages.isSpawnling(p) && !p.isCreative() && !p.isSpectator() && !Forms.isDowned(p) && p.level().getDifficulty() != Difficulty.PEACEFUL;
    }

    /** Whether how far it notices this player goes by {@link MonsterSight#noticed}. A hidden player's goes by how well they hide. */
    public static boolean notices(@Nullable Entity looker, ServerPlayer p) {
        return !Stealth.isHidden(p) && (reads(looker, p) || on() && PillagerPeople.isOne(looker) && PillagerPeople.reads(p));
    }

    private static boolean undead(Entity e) { return e.getType().is(EntityTypeTags.UNDEAD); }

    private static double height(ServerPlayer p) { return p.getScale() * MonsterSight.HUMAN; }

    private static double noticed(Entity looker, ServerPlayer p) {
        Eyes eyes = !MonsterSight.vanilla(id(looker)) ? Eyes.ANY : looker instanceof Spider ? Eyes.SPIDER : looker instanceof Drowned ? Eyes.DROWNED : Eyes.ANY;
        return MonsterSight.noticed(height(p), Forms.abilities(p), p.isInWater(), eyes);
    }

    // ---- being noticed ---------------------------------------------------------------------------------------------

    private static void visibility(LivingEvent.LivingVisibilityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && notices(e.getLookingEntity(), p)) e.modifyVisibility(noticed(e.getLookingEntity(), p));
    }

    /** One that noticed a body from beyond its usual range follows it as far, or it would lose it again at once. */
    private static void targets(LivingChangeTargetEvent e) {
        if (!(e.getEntity() instanceof Mob m) || !(m instanceof Enemy) || m.level().isClientSide || e.getNewAboutToBeSetTarget() == m.getTarget()) return;
        var range = m.getAttribute(Attributes.FOLLOW_RANGE);
        if (range == null) return;
        double more = e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && notices(m, p) ? noticed(m, p) - 1 : 0;
        if (more > 0) range.addOrUpdateTransientModifier(new AttributeModifier(LOOKS_FURTHER, more, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else range.removeModifier(LOOKS_FURTHER);
    }

    // ---- what they do about it -------------------------------------------------------------------------------------

    private static void joins(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof PathfinderMob m) || !(m instanceof Enemy) || !MonsterSight.reads(id(m), m.getType().is(Tags.EntityTypes.BOSSES), false)
                || m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof HoldBack)) return;
        m.goalSelector.addGoal(1, new HoldBack(m));
        EntityType<?> type = m.getType();
        // Beside the wolves, cats and ocelots they keep away from anyway, with the same distance and speeds.
        if (type == EntityType.SKELETON || type == EntityType.STRAY || type == EntityType.BOGGED) m.goalSelector.addGoal(3, new KeepAway(m, Abilities.BITE));
        if (type == EntityType.CREEPER) m.goalSelector.addGoal(3, new KeepAway(m, Abilities.POUNCE));
        if (type == EntityType.SPIDER || type == EntityType.CAVE_SPIDER) m.goalSelector.addGoal(3, new LongLeap(m));
    }

    private static void hurt(LivingDamageEvent.Post e) {
        if (e.getEntity().level().isClientSide || !(e.getEntity() instanceof Mob m) || !(e.getSource().getEntity() instanceof ServerPlayer p) || e.getNewDamage() <= 0 || !reads(m, p)) return;
        Mind mind = mind(m);
        mind.meeting(p, m.level().getGameTime()).hurt();
        if (p.getUUID().equals(mind.flaredBy)) mind.flaredUntil = 0;
    }

    /** A player's Flare turns living monsters that are after them, if the player has at least their health. */
    public static void flared(ServerPlayer p) {
        long now = p.level().getGameTime();
        for (PathfinderMob m : p.serverLevel().getEntitiesOfClass(PathfinderMob.class, p.getBoundingBox().inflate(MonsterSight.FLARE_RANGE),
                m -> m.isAlive() && m.getTarget() == p && m.distanceTo(p) <= MonsterSight.FLARE_RANGE && reads(m, p))) {
            if (!MonsterSight.flinches(undead(m), MonsterSight.vanilla(id(m)), m.getMaxHealth(), p.getMaxHealth()) || !m.getSensing().hasLineOfSight(p)) continue;
            Mind mind = mind(m);
            if (now < mind.flareRests) continue;
            mind.flaredBy = p.getUUID();
            mind.flaredUntil = now + MonsterSight.FLARE_TICKS;
            mind.flareRests = now + MonsterSight.FLARE_REST;
        }
    }

    /** How many monsters are near this player and see them, {@code m} itself counted. One that is after nobody, such as a calm enderman, isn't. */
    private static int pack(Mob m, ServerPlayer p) {
        return 1 + p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(MonsterSight.PACK_RANGE), o -> o != m && o instanceof Enemy && o.isAlive()
                && !id(o).startsWith(Primordia.MODID + ":") && (!(o instanceof NeutralMob) || o.getTarget() == p)
                && o.distanceTo(p) <= MonsterSight.PACK_RANGE && o.getSensing().hasLineOfSight(p)).size();
    }

    /** Whether it fights hand to hand. Creepers don't, nor whoever shoots or throws. */
    private static boolean melee(Mob m) {
        return !(m instanceof Creeper) && !(m instanceof Drowned && m.getMainHandItem().is(Items.TRIDENT))
                && m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof MeleeAttackGoal);
    }

    /**
     * It sees a body that is too much for it alone and waits six to eight blocks off, facing it, until others come, it is
     * hurt or crowded, or its time is up. A living one backs away from a body that intimidates, and from a Flare.
     */
    public static final class HoldBack extends Goal {
        private final PathfinderMob mob;
        private boolean away, halted;

        private HoldBack(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return holds(MonsterSight.HOLD_FAR); }

        @Override
        public boolean canContinueToUse() { return holds(away ? MonsterSight.BACKED_LET_GO : MonsterSight.HOLD_LET_GO); }

        private boolean holds(double within) {
            if (!(mob.getTarget() instanceof ServerPlayer p) || !p.isAlive() || !reads(mob, p)) return false;
            long now = mob.level().getGameTime();
            Mind mind = mind(mob);
            Meeting met = mind.meeting(p, now);
            met.seen(now);
            if (!mob.getSensing().hasLineOfSight(p)) return false;
            if (mind.turnedBy(p, now)) return away = true;
            double health = mob.getMaxHealth(), theirs = p.getMaxHealth(), distance = mob.distanceTo(p);
            if (met.in() || distance > within || !MonsterSight.tooBigAlone(health, theirs) || !melee(mob)) return false;
            boolean vanilla = MonsterSight.vanilla(id(mob));
            if (vanilla && mob instanceof Spider && MonsterSight.small(height(p))) return false; // a small body is its meal, however tough
            if (!met.holds(now, health, pack(mob, p), theirs, distance, mob.level().getDifficulty() == Difficulty.HARD)) return false;
            away = MonsterSight.backsAway(undead(mob), vanilla, Forms.abilities(p));
            return true;
        }

        @Override
        public void start() { halt(); }

        @Override
        public void stop() {
            halt();
            away = halted = false;
        }

        /** Stops where it is. A spider's navigation goes on to the last place it was asked for a path to, so it is asked for this one. */
        private void halt() {
            if (halted) return;
            mob.getNavigation().stop();
            if (mob instanceof Spider) mob.getNavigation().createPath(mob.blockPosition(), 0);
            halted = true;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            LivingEntity p = mob.getTarget();
            if (p == null) return;
            if (mob instanceof Creeper c) c.setSwellDir(-1); // its fuse goes out, as when whoever it is after gets away
            double distance = mob.distanceTo(p);
            if (away && distance < MonsterSight.BACKED_OFF) {
                if (walkAway(mob, p)) {
                    halted = false;
                    return;
                }
            }
            halt();
            mob.getLookControl().setLookAt(p, 30, 30);
            if (distance < MonsterSight.HOLD_NEAR && !away) stepBack(mob, p);
        }
    }

    /** One step back, still facing them, if it is on open ground: Minecraft's own side step walks forward when it isn't. */
    static void stepBack(Mob mob, LivingEntity p) {
        Vec3 back = mob.position().subtract(p.position()).multiply(1, 0, 1).normalize();
        var there = mob.getBoundingBox().move(back);
        if (!mob.onGround() || !mob.level().noCollision(mob, there) || mob.level().noCollision(mob, there.move(0, -1.1, 0)) || mob.level().containsAnyLiquid(there.move(0, -1.1, 0))) return;
        mob.lookAt(p, 30, 30);
        mob.getMoveControl().strafe(-0.5f, 0);
    }

    /** On its way from them, or set out on it. */
    static boolean walkAway(PathfinderMob mob, LivingEntity p) {
        if (!mob.getNavigation().isDone()) return true;
        Vec3 to = DefaultRandomPos.getPosAway(mob, 16, 7, p.position());
        return to != null && p.distanceToSqr(to) > p.distanceToSqr(mob) && mob.getNavigation().moveTo(to.x, to.y, to.z, 1);
    }

    /** As it keeps away from a wolf or a cat, it keeps away from a body with what makes those dreaded. */
    public static final class KeepAway extends AvoidEntityGoal<Player> {
        private KeepAway(PathfinderMob mob, String ability) {
            super(mob, Player.class, dreads(mob, ability), 6, 1, 1.2, EntitySelector.NO_CREATIVE_OR_SPECTATOR::test);
        }

        private static Predicate<LivingEntity> dreads(PathfinderMob mob, String ability) {
            return o -> o instanceof ServerPlayer p && reads(mob, p) && Forms.has(p, ability);
        }
    }

    /** A spider's leap from a little further off, at a small body only. */
    private static final class LongLeap extends Goal {
        private final PathfinderMob mob;
        @Nullable private LivingEntity at;

        private LongLeap(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.JUMP, Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!(mob.getTarget() instanceof ServerPlayer p) || mob.hasControllingPassenger() || !mob.onGround()) return false;
            double d = mob.distanceTo(p);
            if (d <= MonsterSight.LEAP_FROM || d > MonsterSight.LEAP_TO || !reads(mob, p) || !MonsterSight.small(height(p)) || !mob.getSensing().hasLineOfSight(p)) return false;
            at = p;
            return mob.getRandom().nextInt(reducedTickDelay(5)) == 0;
        }

        @Override
        public boolean canContinueToUse() { return !mob.onGround(); }

        @Override
        public void start() {
            Vec3 to = at.position().subtract(mob.position()).multiply(1, 0, 1), now = mob.getDeltaMovement();
            if (to.lengthSqr() > 1e-7) to = to.normalize().scale(0.4 * MonsterSight.SPIDER).add(now.scale(0.2));
            mob.setDeltaMovement(to.x, 0.4, to.z);
        }

        @Override
        public void stop() { at = null; }
    }
}
