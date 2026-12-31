package dev.primordia.neoforge.nest;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.api.event.RaidEvent;
import dev.primordia.neoforge.clock.WorldClock;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.RaidRules;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.social.Social;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import dev.primordia.core.nest.RaidRoles;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Nest raids. At night, while a level 2+ owner is within 128 blocks of their home Nest, there is a 10% chance
 * (never two nights running) that a species they've angered comes for the Nest's food. Raiders are announced 30
 * seconds ahead and take one stack of food if they reach the Nest. Beating them off or impressing their leader
 * pays DNA. After the first raid, one of them may go for an egg instead ({@link EggThieves}); allied wild creatures nearby join in. No blocks are harmed.
 */
public final class Raids {
    private Raids() {}

    /** Entity tag on raiders. Raiders don't flee like other herbivores (see {@code CreatureEntity}). */
    public static final String RAIDER_TAG = "primordia_raider";

    public enum Outcome { DEFENDED, CALMED, FOOD_TAKEN, GAVE_UP, CALLED_OFF }

    /** One raid on one owner's Nest. */
    public static final class Raid {
        public final UUID owner;
        public final ResourceKey<Level> dim;
        public final BlockPos nest;
        public final String species, name;
        final Genome genome;
        final int count;
        final long arriveAt;
        /** The side a Scout saw them on, as an angle in the x-z plane; NaN when nobody did, and they come from all round. */
        double side = Double.NaN;
        /** Whether one of them may go for an egg: not in a player's first raid. The one that does, the egg it wants (null: none any more) and where it came from. */
        public boolean wantsEggs;
        @Nullable public CreatureEntity thief;
        @Nullable public BlockPos egg;
        Vec3 thiefFrom = Vec3.ZERO;
        public final List<CreatureEntity> raiders = new ArrayList<>();
        /** Drowned that came along to a Reef Nest: they don't count for how it ends, and leave with it. */
        public final List<Mob> pests = new ArrayList<>();
        /** The layer the Nest is in, as the raiders came. */
        Dwelling place = Dwelling.LAND;
        @Nullable public Outcome outcome;
        /** When the leader fell and the rest began to run (-1: still raiding). */
        long routedAt = -1;

        Raid(UUID owner, ResourceKey<Level> dim, BlockPos nest, String species, String name, Genome genome, int count, long arriveAt) {
            this.owner = owner;
            this.dim = dim;
            this.nest = nest;
            this.species = species;
            this.name = name;
            this.genome = genome;
            this.count = count;
            this.arriveAt = arriveAt;
        }

        /** Ticks until the raiders arrive. */
        public long warning(MinecraftServer server) { return arriveAt - WorldClock.now(server); }

        /** A Scout saw them coming, and from which side. */
        public boolean scouted() { return !Double.isNaN(side); }

        public boolean spawned() { return !raiders.isEmpty(); }

        @Nullable public CreatureEntity leader() { return raiders.isEmpty() ? null : raiders.get(0); }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Raid>> active = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a raid needs its owner by the Nest, so the world closing calls it off (see register)
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> raiderIds = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: raiders spawned this session

    static void register() {
        WorldClock.everyPlayer(20, Raids::nightlyRoll);
        WorldClock.every(10, Raids::tickAll);
        // Remember the body of every wild species a player hurts: only those can turn Wary or Hostile.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && !c.isTame() && !c.isApex() && e.getSource().getEntity() instanceof ServerPlayer p) {
                c.speciesBody().ifPresent(g -> SpeciesRegistry.get(p.server).ensureWild(g, c.speciesName()));
            }
        });
        // Raiders left over from a raid that no longer exists (a restart) don't come back.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getTags().contains(RAIDER_TAG) && !raiderIds.get().contains(e.getEntity().getUUID())
                    && !(e.getEntity() instanceof CreatureEntity c && EggThieves.returns(c))) {
                e.setCanceled(true);
            }
        });
        // Closing the world takes the owner away from their Nest, which calls a raid off; the raiders leave now.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
    }

    @Nullable
    public static Raid raidOn(UUID owner) {
        return active.get().get(owner);
    }

    /** Whether a raid is coming to, or at, the Nest at {@code nest}. */
    public static boolean at(net.minecraft.core.GlobalPos nest) {
        return active.get().values().stream().anyMatch(r -> r.outcome == null && r.nest.equals(nest.pos()) && r.dim.equals(nest.dimension()));
    }

    /** Whether a raid is coming to, or at, a Nest within {@code range} blocks of {@code pos}. */
    public static boolean near(ResourceKey<Level> dim, BlockPos pos, double range) {
        return active.get().values().stream().anyMatch(r -> r.outcome == null && r.dim.equals(dim) && r.nest.distSqr(pos) <= range * range);
    }

    /** Once a night, near their Nest, a player may be raided. */
    static void nightlyRoll(ServerPlayer p) {
        if (!dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.NEST_RAIDS) || active.get().containsKey(p.getUUID())) return;
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RAIDS)
                || !dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(p.server)) return;
        long dayTime = WorldClock.dayTime(p.server);
        if (!RaidRules.isNight(dayTime)) return;
        long today = RaidRules.day(dayTime);
        NestProgress np = NestFeatures.get(p);
        if (np.lastRolledDay() == today) return;
        List<GlobalPos> home = p.getData(Primordia.HOME);
        if (home.isEmpty() || !home.get(0).dimension().equals(p.level().dimension())) return;
        double distance = Math.sqrt(home.get(0).pos().getCenter().distanceToSqr(p.position()));
        if (distance > RaidRules.OWNER_RANGE) return; // roll later tonight, if they come home
        NestFeatures.set(p, np.rolled(today));
        if (!RaidRules.eligible(NestConfig.get(NestConfig.RAIDS), Evolution.get(p).level(), distance, today, np.lastRaidDay())) return;
        if (!RaidRules.rolls(p.getRandom().nextDouble())) return;
        SpeciesRegistry registry = SpeciesRegistry.get(p.server);
        Set<String> wild = new HashSet<>();
        NestBlockEntity nest = Nests.home(p);
        // Only a kind that swims comes for a Nest on the seabed.
        boolean reef = nest != null && nest.place() == Dwelling.WATER;
        for (var sp : registry.all()) if (sp.wild() && (!reef || swims(sp.body()))) wild.add(sp.id().toString());
        Optional<String> species = RaidRules.raidingSpecies(dev.primordia.neoforge.faction.Relations.speciesStandings(p), wild);
        if (species.isEmpty() || nest == null) return;
        var entry = registry.find(species.get()).orElseThrow();
        if (start(p, nest, species.get(), entry.name(), entry.body(), RaidRules.WARNING_TICKS) != null) {
            NestFeatures.set(p, NestFeatures.get(p).raided(today));
        }
    }

    private static boolean swims(Genome body) {
        var can = dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).abilities();
        return can.contains(dev.primordia.core.companion.Abilities.SWIM) || can.contains(dev.primordia.core.companion.Abilities.GILLS);
    }

    /**
     * Announces a raid on {@code owner}'s Nest; raiders arrive after {@code warningTicks}. Returns null if a
     * {@link RaidEvent.Start} listener cancelled it.
     */
    @Nullable
    public static Raid start(ServerPlayer owner, NestBlockEntity nest, String species, String name, Genome genome, int warningTicks) {
        Level level = nest.getLevel();
        if (NeoForge.EVENT_BUS.post(new RaidEvent.Start(owner, nest.getBlockPos(), species)).isCanceled()) return null;
        boolean seen = warningTicks > 0 && NestCare.scouted(nest);
        if (seen) warningTicks *= dev.primordia.core.nest.NestScouting.WARNING;
        Raid r = new Raid(owner.getUUID(), level.dimension(), nest.getBlockPos(), species, name, genome,
                RaidRules.raiders(Evolution.get(owner).level()), WorldClock.now(owner.server) + warningTicks);
        r.wantsEggs = NestFeatures.get(owner).lastRaidDay() != NestProgress.NEW.lastRaidDay();
        if (seen) r.side = level.getRandom().nextDouble() * Math.PI * 2;
        active.get().put(owner.getUUID(), r);
        Notify.Toast.of("alert.raid").title("nest.raids.raiders_are_coming_for", name)
                .detail(Notify.text("nest.raids.drive_them_off_or", dev.primordia.neoforge.util.Where.describe(owner, level.dimension().location().toString(), nest.getBlockPos().getX(), nest.getBlockPos().getY(), nest.getBlockPos().getZ())))
                .icon(dev.primordia.neoforge.Primordia.NEST_ITEM.get()).about(java.util.Collections.nCopies(Math.min(3, r.count), genome)).arrives(warningTicks).alert().send(owner);
        if (seen) Notify.event(owner, "pack", "nest.scout.raid", dev.primordia.neoforge.util.Where.compass(Math.cos(r.side), Math.sin(r.side)));
        owner.serverLevel().playSound(null, owner.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 0.8f, 1.3f);
        return r;
    }

    public static void tickAll(MinecraftServer server) {
        for (Raid r : List.copyOf(active.get().values())) tick(server, r);
        EggThieves.tick(server);
    }

    private static void tick(MinecraftServer server, Raid r) {
        ServerPlayer owner = server.getPlayerList().getPlayer(r.owner);
        ServerLevel level = server.getLevel(r.dim);
        Vec3 centre = Vec3.atBottomCenterOf(r.nest);
        if (owner == null || level == null || owner.level() != level || owner.position().distanceTo(centre) > RaidRules.OWNER_RANGE
                || !(level.getBlockEntity(r.nest) instanceof NestBlockEntity nest)) {
            end(server, r, Outcome.CALLED_OFF, null);
            return;
        }
        long now = WorldClock.now(server);
        if (!r.spawned()) {
            if (now >= r.arriveAt) spawn(level, r, nest.place());
            return;
        }
        CreatureEntity leader = r.leader();
        if (leader != null && leader.isTame()) {
            end(server, r, Outcome.CALMED, nest);
            return;
        }
        List<CreatureEntity> alive = new ArrayList<>();
        for (CreatureEntity c : r.raiders) {
            if (c.isAlive() && !c.isRemoved()) alive.add(c);
            else if (c.getRemovalReason() != null && !c.getRemovalReason().shouldDestroy()) {
                end(server, r, Outcome.CALLED_OFF, nest); // unloaded with its chunk
                return;
            }
        }
        if (alive.isEmpty()) { end(server, r, Outcome.DEFENDED, nest); return; }
        // The leader fell (plan C2): the rest break and run, and the Nest is safe.
        if (r.routedAt < 0 && leader != null && !leader.isAlive()) {
            r.routedAt = now;
            Notify.event(owner, "pack", Optional.ofNullable(r.genome), "nest.raids.raid_leader_down_rest", r.name);
        }
        if (r.routedAt >= 0) {
            if (now - r.routedAt >= RaidRoles.ROUT_TICKS) { end(server, r, Outcome.DEFENDED, nest); return; }
            for (CreatureEntity c : alive) flee(c, centre);
            return;
        }
        if (now > r.arriveAt + RaidRules.GIVE_UP_TICKS) { end(server, r, Outcome.GAVE_UP, nest); return; }
        for (int i = 0; i < r.raiders.size(); i++) {
            CreatureEntity c = r.raiders.get(i);
            if (!c.isAlive() || c.isRemoved() || EggThieves.seeks(level, r, c, now)) continue; // a thief is the last of them, so taking it out here skips nobody
            if (c.position().distanceToSqr(centre) <= RaidRules.REACH * RaidRules.REACH) {
                end(server, r, Outcome.FOOD_TAKEN, nest);
                return;
            }
            role(c, RaidRoles.role(i, dev.primordia.core.companion.Shot.isRanged(c.abilities())), centre, now, r.place);
        }
        if (now % 40 < 10) rallyAllies(level, owner, centre, alive);
    }

    /** One raider's job this tick (plan C2). */
    private static void role(CreatureEntity c, RaidRoles.Role role, Vec3 centre, long now, Dwelling place) {
        LivingEntity t = c.getTarget();
        switch (role) {
            case BRUTE -> {
                // Straight for the Nest; it only turns on what hit it just now.
                if (t != null && (c.getLastHurtByMob() != t || c.tickCount - c.getLastHurtByMobTimestamp() > RaidRoles.BRUTE_GRUDGE_TICKS)) {
                    c.setTarget(null);
                    t = null;
                }
            }
            case SPITTER -> {
                if (t != null && dev.primordia.neoforge.util.Ticks.every(c, 10)) {
                    int step = RaidRoles.spitterStep(c.distanceTo(t));
                    Vec3 away = c.position().subtract(t.position()).multiply(1, 0, 1).normalize();
                    if (step < 0) {
                        Vec3 to = c.position().add(away.scale(4));
                        c.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
                    } else if (step == 0) c.getNavigation().stop();
                }
            }
            case SKIRMISHER -> {
                // Comes round the side before it closes in.
                if (t != null && dev.primordia.neoforge.util.Ticks.every(c, 10) && c.distanceTo(t) > RaidRoles.FLANK_UNTIL + 1) {
                    Vec3 in = t.position().subtract(c.position()).multiply(1, 0, 1).normalize();
                    Vec3 side = new Vec3(-in.z, 0, in.x).scale((c.getId() & 1) == 0 ? RaidRoles.FLANK_OFFSET : -RaidRoles.FLANK_OFFSET);
                    Vec3 to = t.position().add(side);
                    c.getNavigation().moveTo(to.x, to.y, to.z, 1.25);
                }
            }
            case LEADER -> {}
        }
        if (t == null && (c.getNavigation().isDone() || role == RaidRoles.Role.BRUTE && now % 20 == 0)) {
            if (place == Dwelling.UNDERGROUND) dev.primordia.neoforge.tribe.CampWay.approach((ServerLevel) c.level(), c, BlockPos.containing(centre), 1.15);
            else c.getNavigation().moveTo(centre.x, centre.y, centre.z, 1.15);
        }
    }

    /** Running from the Nest after the leader fell. */
    private static void flee(CreatureEntity c, Vec3 centre) {
        c.setTarget(null);
        if (!dev.primordia.neoforge.util.Ticks.every(c, 10)) return;
        Vec3 away = c.position().subtract(centre).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
        Vec3 to = c.position().add(away.normalize().scale(12));
        c.getNavigation().moveTo(to.x, to.y, to.z, 1.4);
    }

    /** A raider within {@link RaidRoles#AURA_RANGE} of its raid's living leader (not the leader itself). */
    public static boolean leaderNear(CreatureEntity c) {
        if (!c.getTags().contains(RAIDER_TAG)) return false;
        for (Raid r : active.get().values()) {
            CreatureEntity leader = r.leader();
            if (leader == null || leader == c || !leader.isAlive() || r.routedAt >= 0 || !r.raiders.contains(c)) continue;
            return leader.distanceTo(c) <= RaidRoles.AURA_RANGE;
        }
        return false;
    }

    /** Wild creatures of a species allied with the owner turn on the raiders. */
    private static void rallyAllies(ServerLevel level, ServerPlayer owner, Vec3 centre, List<CreatureEntity> raiders) {
        for (CreatureEntity a : level.getEntitiesOfClass(CreatureEntity.class, new AABB(centre, centre).inflate(RaidRules.ALLY_RANGE),
                a -> a.isAlive() && !a.isTame() && a.getTarget() == null && !a.getTags().contains(RAIDER_TAG)
                        && dev.primordia.neoforge.faction.Relations.band(owner, Social.species(a)) == Reputation.Band.ALLIED)) {
            CreatureEntity nearest = null;
            for (CreatureEntity r : raiders) if (nearest == null || a.distanceToSqr(r) < a.distanceToSqr(nearest)) nearest = r;
            a.setTarget(nearest);
        }
    }

    /** How often a raider looks for water to come from before it stays away. */
    private static final int WATER_TRIES = 8;
    /** Drowned that come along to a Reef Nest at night. */
    private static final int DROWNED = 2;

    /** Where one of a raid appears: on the surface, in open water off a Reef Nest, or on the way in to a Den. */
    private static Optional<Vec3> arrival(ServerLevel level, Raid r, List<BlockPos> taken) {
        var rng = level.getRandom();
        for (int tries = 0; tries < (r.place == Dwelling.WATER ? WATER_TRIES : 1); tries++) {
            double angle = Double.isNaN(r.side) ? rng.nextDouble() * Math.PI * 2 : r.side + (rng.nextDouble() - 0.5) * Math.PI / 4;
            double dist = RaidRules.SPAWN_MIN + rng.nextDouble() * (RaidRules.SPAWN_MAX - RaidRules.SPAWN_MIN);
            if (r.place == Dwelling.UNDERGROUND) return dev.primordia.neoforge.tribe.CampWay.deepArrival(level, r.nest, angle, dist, taken).map(p -> {
                taken.add(p);
                return Vec3.atBottomCenterOf(p);
            });
            int x = r.nest.getX() + (int) Math.round(Math.cos(angle) * dist), z = r.nest.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (r.place != Dwelling.WATER) return Optional.of(new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5));
            // As deep as the Nest, or over the bed where that is higher.
            int y = Math.max(r.nest.getY() + 1, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + 1);
            BlockPos p = new BlockPos(x, y, z);
            if (level.getFluidState(p).is(FluidTags.WATER) && level.getFluidState(p.above()).is(FluidTags.WATER)) return Optional.of(Vec3.atBottomCenterOf(p));
        }
        return Optional.empty();
    }

    private static void spawn(ServerLevel level, Raid r, Dwelling place) {
        var rng = level.getRandom();
        r.place = place;
        List<BlockPos> taken = new ArrayList<>();
        for (int i = 0; i < r.count; i++) {
            Vec3 from = arrival(level, r, taken).orElse(null);
            CreatureEntity c = from == null ? null : Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(r.genome);
            if (place == Dwelling.WATER) c.setDwelling(Dwelling.WATER); // it came by water, so it is at home there
            c.moveTo(from.x, from.y, from.z, rng.nextFloat() * 360, 0);
            c.addTag(RAIDER_TAG);
            c.setPersistenceRequired();
            if (r.raiders.isEmpty()) {
                c.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(r.name) + " raid leader").withStyle(ChatFormatting.GOLD));
                c.addEffect(new MobEffectInstance(MobEffects.GLOWING, RaidRules.GIVE_UP_TICKS + 200, 0, false, false));
            }
            r.raiders.add(c);
            raiderIds.get().add(c.getUUID());
            level.addFreshEntity(c);
        }
        EggThieves.arrive(level, r);
        if (r.raiders.isEmpty()) { // no water or no way for them to come by
            active.get().remove(r.owner);
            return;
        }
        if (place == Dwelling.WATER && level.isNight() && dev.primordia.neoforge.wild.FoodChains.vanillaLife() && level.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL)
            for (int i = 0; i < DROWNED; i++) arrival(level, r, taken).ifPresent(at -> {
                Mob d = EntityType.DROWNED.create(level);
                if (d == null) return;
                d.moveTo(at.x, at.y, at.z, rng.nextFloat() * 360, 0);
                d.setTarget(level.getServer().getPlayerList().getPlayer(r.owner));
                if (level.addFreshEntity(d)) r.pests.add(d);
            });
    }

    static void end(MinecraftServer server, Raid r, Outcome outcome, @Nullable NestBlockEntity nest) {
        r.outcome = outcome;
        active.get().remove(r.owner);
        for (Mob d : r.pests) if (d.isAlive()) d.discard();
        if (nest != null && outcome != Outcome.CALLED_OFF && outcome != Outcome.FOOD_TAKEN) NestCare.raidHeld(nest);
        NeoForge.EVENT_BUS.post(new RaidEvent.End(r.owner, r.nest, r.species, outcome.name()));
        ServerPlayer owner = server.getPlayerList().getPlayer(r.owner);
        switch (outcome) {
            case DEFENDED -> {
                if (owner != null) {
                    Notify.news(owner, Notify.Tone.NEWS, "nest.raids.nest_safe_raiders_are", r.name);
                    Progression.giveDna(owner, RaidRules.DEFENDED_DNA, "defended the Nest");
                }
            }
            case CALMED -> {
                for (CreatureEntity c : r.raiders) {
                    c.removeTag(RAIDER_TAG);
                    raiderIds.get().remove(c.getUUID());
                    if (!c.isTame()) c.getNavigation().stop();
                }
                if (owner != null) {
                    Notify.event(owner, "pack", Optional.ofNullable(r.genome), "nest.raids.impressed_raid_leader_call", r.name);
                    Progression.giveDna(owner, RaidRules.CALMED_DNA, "calmed a raid");
                }
                return;
            }
            case FOOD_TAKEN -> {
                int taken = nest == null ? 0 : nest.takeFood(RaidRules.foodTaken(nest.food()));
                if (nest != null) NestCare.raidTook(nest, taken);
                if (owner != null) dev.primordia.neoforge.util.Notify.event(owner, "pack", Component.literal(taken > 0
                        ? "The " + r.name + " raiders reached your Nest and carried off " + taken + " food."
                        : "The " + r.name + " raiders reached your Nest, found no food and left.").withStyle(ChatFormatting.RED));
            }
            case GAVE_UP -> {
                if (owner != null) Notify.news(owner, Notify.Tone.NOTE, "nest.raids.raiders_give_up_slip", r.name);
            }
            case CALLED_OFF -> {
                if (owner != null && r.spawned()) Notify.news(owner, Notify.Tone.NOTE, "nest.raids.with_away_from_nest", r.name);
            }
        }
        // Everyone still raiding leaves: they melt back into the wild.
        for (CreatureEntity c : r.raiders) {
            raiderIds.get().remove(c.getUUID());
            if (c.isAlive() && !c.isRemoved() && !c.isTame()) {
                if (c.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                }
                c.discard();
            }
        }
    }

    public static void stopping(MinecraftServer server) {
        for (Raid r : List.copyOf(active.get().values())) end(server, r, Outcome.CALLED_OFF, null);
        EggThieves.stopping();
        reset();
    }

    /** Cleared between game tests. */
    public static void reset() {
        active.get().clear();
        raiderIds.get().clear();
        EggThieves.reset();
    }

    /** {@code c} is no raider any more, and stays about as one of the wild. */
    static void leaves(CreatureEntity c) {
        c.removeTag(RAIDER_TAG);
        raiderIds.get().remove(c.getUUID());
    }

    /** Whether {@code c} came with a Nest raid that is still about. */
    public static boolean raiding(CreatureEntity c) { return raiderIds.get().contains(c.getUUID()); }

    /** Whether {@code c} is on its way to an egg. */
    static boolean wantsEgg(CreatureEntity c) {
        for (Raid r : active.get().values()) if (r.thief == c && r.egg != null && r.routedAt < 0) return true;
        return false;
    }

    static boolean isRaider(Entity e) {
        return e.getTags().contains(RAIDER_TAG);
    }
}
