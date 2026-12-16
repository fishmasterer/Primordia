package dev.primordia.neoforge.nest;

import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.api.event.RaidEvent;
import dev.primordia.neoforge.clock.WorldClock;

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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
 * pays DNA; allied wild creatures nearby join in. No blocks are harmed.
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
        public final List<CreatureEntity> raiders = new ArrayList<>();
        @Nullable public Outcome outcome;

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

        public boolean spawned() { return !raiders.isEmpty(); }

        @Nullable public CreatureEntity leader() { return raiders.isEmpty() ? null : raiders.get(0); }
    }

    private static final Map<UUID, Raid> active = new HashMap<>();
    private static final Set<UUID> raiderIds = new HashSet<>();

    static void register() {
        WorldClock.everyPlayer(20, Raids::nightlyRoll);
        WorldClock.every(10, Raids::tickAll);
        // Remember the body of every wild species a player hurts: only those can turn Wary or Hostile.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && !c.isTame() && !c.isApex() && e.getSource().getEntity() instanceof ServerPlayer p) {
                c.genome().ifPresent(g -> SpeciesRegistry.get(p.server).ensureWild(g, c.getName().getString()));
            }
        });
        // Raiders left over from a raid that no longer exists (a restart) don't come back.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getTags().contains(RAIDER_TAG) && !raiderIds.contains(e.getEntity().getUUID())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            active.clear();
            raiderIds.clear();
        });
    }

    @Nullable
    public static Raid raidOn(UUID owner) {
        return active.get(owner);
    }

    /** Once a night, near their Nest, a player may be raided. */
    static void nightlyRoll(ServerPlayer p) {
        if (!dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.NEST_RAIDS) || active.containsKey(p.getUUID())) return;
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
        for (var sp : registry.all()) if (sp.wild()) wild.add(sp.id().toString());
        Optional<String> species = RaidRules.raidingSpecies(dev.primordia.neoforge.faction.Relations.speciesStandings(p), wild);
        NestBlockEntity nest = Nests.home(p);
        if (species.isEmpty() || nest == null) return;
        var entry = registry.find(species.get()).orElseThrow();
        if (start(p, nest, species.get(), entry.name(), entry.body(), RaidRules.WARNING_TICKS) != null) {
            NestFeatures.set(p, NestFeatures.get(p).raided(today));
        }
    }

    /**
     * Announces a raid on {@code owner}'s Nest; raiders arrive after {@code warningTicks}. Returns null if a
     * {@link RaidEvent.Start} listener cancelled it.
     */
    @Nullable
    public static Raid start(ServerPlayer owner, NestBlockEntity nest, String species, String name, Genome genome, int warningTicks) {
        Level level = nest.getLevel();
        if (NeoForge.EVENT_BUS.post(new RaidEvent.Start(owner, nest.getBlockPos(), species)).isCanceled()) return null;
        Raid r = new Raid(owner.getUUID(), level.dimension(), nest.getBlockPos(), species, name, genome,
                RaidRules.raiders(Evolution.get(owner).level()), WorldClock.now(owner.server) + warningTicks);
        active.put(owner.getUUID(), r);
        owner.sendSystemMessage(Component.literal(name + " raiders are coming for the food at your home Nest " + where(owner, nest.getBlockPos(), level) + "! ").withStyle(ChatFormatting.RED)
                .append(Component.literal("Drive them off, or impress their leader, within " + warningTicks / 20 + " s.")
                        .withStyle(ChatFormatting.GRAY)));
        owner.serverLevel().playSound(null, owner.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.8f, 1.3f);
        return r;
    }

    /**
     * Which Nest, for players with more than one (a migration trail leaves Nests behind): its position, and its
     * distance and direction from the player when it isn't right here.
     */
    static String where(ServerPlayer p, net.minecraft.core.BlockPos pos, Level nestLevel) {
        String at = "(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")";
        if (nestLevel == null || p.level() != nestLevel) return at;
        double dx = pos.getX() + 0.5 - p.getX(), dz = pos.getZ() + 0.5 - p.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        if (dist < 8) return at;
        String[] dirs = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        double deg = Math.toDegrees(Math.atan2(-dx, dz)); // 0 = south (+z), 90 = west, as Minecraft's yaw
        String dir = dirs[(int) Math.floorMod(Math.round(deg / 45.0), 8)];
        return at + ", " + dist + " blocks " + dir;
    }

    public static void tickAll(MinecraftServer server) {
        for (Raid r : List.copyOf(active.values())) tick(server, r);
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
            if (now >= r.arriveAt) spawn(level, r);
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
        if (now > r.arriveAt + RaidRules.GIVE_UP_TICKS) { end(server, r, Outcome.GAVE_UP, nest); return; }
        for (CreatureEntity c : alive) {
            if (c.position().distanceToSqr(centre) <= RaidRules.REACH * RaidRules.REACH) {
                end(server, r, Outcome.FOOD_TAKEN, nest);
                return;
            }
            if (c.getTarget() == null && c.getNavigation().isDone()) {
                c.getNavigation().moveTo(centre.x, centre.y, centre.z, 1.15);
            }
        }
        if (now % 40 < 10) rallyAllies(level, owner, centre, alive);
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

    private static void spawn(ServerLevel level, Raid r) {
        var rng = level.getRandom();
        for (int i = 0; i < r.count; i++) {
            double angle = rng.nextDouble() * Math.PI * 2;
            double dist = RaidRules.SPAWN_MIN + rng.nextDouble() * (RaidRules.SPAWN_MAX - RaidRules.SPAWN_MIN);
            int x = r.nest.getX() + (int) Math.round(Math.cos(angle) * dist), z = r.nest.getZ() + (int) Math.round(Math.sin(angle) * dist);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(r.genome);
            c.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            c.addTag(RAIDER_TAG);
            c.setPersistenceRequired();
            if (i == 0) {
                c.setCustomName(Component.literal(r.name + " raid leader").withStyle(ChatFormatting.GOLD));
                c.addEffect(new MobEffectInstance(MobEffects.GLOWING, RaidRules.GIVE_UP_TICKS + 200, 0, false, false));
            }
            r.raiders.add(c);
            raiderIds.add(c.getUUID());
            level.addFreshEntity(c);
        }
        if (r.raiders.isEmpty()) active.remove(r.owner);
    }

    static void end(MinecraftServer server, Raid r, Outcome outcome, @Nullable NestBlockEntity nest) {
        r.outcome = outcome;
        active.remove(r.owner);
        NeoForge.EVENT_BUS.post(new RaidEvent.End(r.owner, r.nest, r.species, outcome.name()));
        ServerPlayer owner = server.getPlayerList().getPlayer(r.owner);
        switch (outcome) {
            case DEFENDED -> {
                if (owner != null) {
                    owner.sendSystemMessage(Component.literal("Your Nest is safe: the " + r.name + " raiders are beaten.").withStyle(ChatFormatting.GREEN));
                    Progression.giveDna(owner, RaidRules.DEFENDED_DNA, "defended the Nest");
                }
            }
            case CALMED -> {
                for (CreatureEntity c : r.raiders) {
                    c.removeTag(RAIDER_TAG);
                    raiderIds.remove(c.getUUID());
                    if (!c.isTame()) c.getNavigation().stop();
                }
                if (owner != null) {
                    owner.sendSystemMessage(Component.literal("You impressed the raid leader, and the " + r.name + " call off the raid.")
                            .withStyle(ChatFormatting.GREEN));
                    Progression.giveDna(owner, RaidRules.CALMED_DNA, "calmed a raid");
                }
                return;
            }
            case FOOD_TAKEN -> {
                int taken = nest == null ? 0 : nest.takeFood(RaidRules.foodTaken(nest.food()));
                if (owner != null) owner.sendSystemMessage(Component.literal(taken > 0
                        ? "The " + r.name + " raiders reached your Nest and carried off " + taken + " food."
                        : "The " + r.name + " raiders reached your Nest, found no food and left.").withStyle(ChatFormatting.RED));
            }
            case GAVE_UP -> {
                if (owner != null) owner.sendSystemMessage(Component.literal("The " + r.name + " raiders give up and slip away.")
                        .withStyle(ChatFormatting.GRAY));
            }
            case CALLED_OFF -> {
                if (owner != null && r.spawned()) owner.sendSystemMessage(Component.literal("With you away from your Nest, the "
                        + r.name + " raiders lose interest.").withStyle(ChatFormatting.GRAY));
            }
        }
        // Everyone still raiding leaves: they melt back into the wild.
        for (CreatureEntity c : r.raiders) {
            raiderIds.remove(c.getUUID());
            if (c.isAlive() && !c.isRemoved() && !c.isTame()) {
                if (c.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                }
                c.discard();
            }
        }
    }

    /** Cleared between game tests. */
    public static void reset() {
        active.clear();
        raiderIds.clear();
    }

    static boolean isRaider(Entity e) {
        return e.getTags().contains(RAIDER_TAG);
    }
}
