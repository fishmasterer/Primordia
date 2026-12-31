package dev.primordia.neoforge.voyage;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.fight.AdriftRules;
import dev.primordia.core.voyage.fight.DropRules;
import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.fight.NpcShips;
import dev.primordia.core.voyage.fight.RaidRules;
import dev.primordia.core.voyage.fight.PlaceStrength;
import dev.primordia.core.voyage.fight.ShipMind;
import dev.primordia.core.voyage.fight.SpacingRules;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * The dangers and surprises over the planets ({@link VoidRules}): Corsairs, the raider ships that hunt pilots on the
 * planets; the Survey scanner; the one-off events that can greet a landing (a Derelict,
 * a meteor shower, an ion storm, a Fold); and the {@code /primordia space} test commands.
 */
public final class Voids {
    private Voids() {}

    public static final DeferredHolder<EntityType<?>, EntityType<CorsairEntity>> CORSAIR = Voyage.ENTITIES.register("corsair",
            () -> EntityType.Builder.<CorsairEntity>of(CorsairEntity::new, MobCategory.MISC)
                    .sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("corsair"));
    /** An empire's ship: it flies and fights as a Corsair does, by its empire's quarrels ({@link EmpireFleets}). */
    public static final DeferredHolder<EntityType<?>, EntityType<CorsairEntity>> EMPIRE_SHIP = Voyage.ENTITIES.register("empire_ship",
            () -> EntityType.Builder.<CorsairEntity>of(CorsairEntity::new, MobCategory.MISC)
                    .sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("empire_ship"));
    public static final DeferredHolder<EntityType<?>, EntityType<FoldEntity>> FOLD = Voyage.ENTITIES.register("fold",
            () -> EntityType.Builder.<FoldEntity>of(FoldEntity::new, MobCategory.MISC)
                    .sized(3f, 3f).clientTrackingRange(16).updateInterval(10).fireImmune().build("fold"));

    /** The events running now, by dimension id, and the server tick each ends. Memory-only: a restart calms the sky. */
    private static final ServerScoped<Map<String, Running>> running = ServerScoped.of(HashMap::new); // memory-only: a restart calms the sky

    record Running(VoidRules.Event event, long ends) {}

    /** The most hull any ship may have. */
    static final double MOST_HULL = 16_384;

    /**
     * How many times tougher than a first level ship this is. Turrets and allied ships hit that much harder, so they
     * bring a ship down in as many shots at any level; players' own guns don't.
     */
    static float toughness(LivingEntity e) {
        if (e instanceof HqGun g) return (float) dev.primordia.core.voyage.fight.NpcShip.strength(strength((ServerLevel) g.level(), g.position(), g.empire));
        return e instanceof CorsairEntity c ? (float) dev.primordia.core.voyage.fight.NpcShip.strength(c.step()) : 1;
    }

    /** Makes a ship one of this kind at a strength step (tests). */
    public static void forTestsKind(CorsairEntity c, ShipKind kind, int step) {
        c.kind = kind;
        c.spec = NpcShips.of(kind);
        c.step = step;
        c.arm();
    }

    static void register(IEventBus modBus) {
        modBus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent e) -> {
            e.put(CORSAIR.get(), ShipEntity.createAttributes().add(Attributes.FOLLOW_RANGE, 64).build());
            e.put(EMPIRE_SHIP.get(), ShipEntity.createAttributes().add(Attributes.FOLLOW_RANGE, 64).build());
        });
        // Vanilla stops any mob's health at 1,024, and a heavy ship at the top step has more hull than that.
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(() -> {
            if (Attributes.MAX_HEALTH.value() instanceof net.minecraft.world.entity.ai.attributes.RangedAttribute hp) hp.maxValue = Math.max(hp.maxValue, MOST_HULL);
        }));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 20 == 0) second(e.getServer());
        });
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(1200, Voids::corsairMinute);
        NeoForge.EVENT_BUS.addListener(Voids::commands);
    }

    static Random random(ServerLevel level) {
        return new Random(level.getRandom().nextLong());
    }

    // ---- landing ----------------------------------------------------------------------------------------------

    /** A ship has landed on a planet: maybe an event greets it. */
    static void landed(ServerPlayer p, ServerLevel to, String id, Planet planet, BlockPos ground) {
        VoidRules.rollEvent(planet.ring(), random(to)).ifPresent(ev -> start(to, ev, ground, p));
    }

    /** Starts an event in this level, around {@code at}. {@code by} hears about it first. */
    public static void start(ServerLevel level, VoidRules.Event ev, BlockPos at, @Nullable ServerPlayer by) {
        Random r = random(level);
        int ring = Planets.at(level).map(Planet::ring).orElse(1);
        switch (ev) {
            case DERELICT -> {
                BlockPos wreck = derelict(level, at, ring, r);
                tell(level, by, "voyage.event.derelict", wreck.getX(), wreck.getZ());
                return;
            }
            case FOLD -> {
                FoldEntity f = FOLD.get().create(level);
                if (f == null) return;
                f.moveTo(at.getX() + 0.5, at.getY() + VoidRules.FOLD_HEIGHT, at.getZ() + 0.5);
                f.life = ev.seconds * 20;
                level.addFreshEntity(f);
                tell(level, by, "voyage.event.fold");
                return;
            }
            default -> {
                running.get().put(Planets.dim(level), new Running(ev, level.getServer().getTickCount() + ev.seconds * 20L));
                tell(level, by, "voyage.event." + ev.id);
            }
        }
    }

    static void tell(ServerLevel level, @Nullable ServerPlayer by, String key, Object... args) {
        for (ServerPlayer pl : level.players()) Notify.chat(pl, Notify.Tone.NEWS, key, args);
        if (by != null && by.level() != level) Notify.chat(by, Notify.Tone.NEWS, key, args);
    }

    /** Whether an event is running in this level now. */
    public static boolean active(Level level, VoidRules.Event ev) {
        Running run = running.get().get(Planets.dim(level));
        return run != null && run.event() == ev;
    }

    /**
     * A small wreck on the ground a short flight away: a broken hull of iron and glass with its engine still glowing,
     * and a chest of salvage.
     */
    static BlockPos derelict(ServerLevel level, BlockPos near, int ring, Random r) {
        double a = r.nextDouble() * Math.PI * 2;
        int d = VoidRules.DERELICT_MIN + r.nextInt(VoidRules.DERELICT_MAX - VoidRules.DERELICT_MIN);
        int x = near.getX() + (int) (Math.cos(a) * d), z = near.getZ() + (int) (Math.sin(a) * d);
        level.getChunk(x >> 4, z >> 4);
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        if (g.getY() <= level.getMinBuildHeight() + 1) g = new BlockPos(x, 64, z);
        // The hull: a tilted run of iron with a glass canopy and a burnt-out engine.
        for (int i = -3; i <= 3; i++) {
            level.setBlockAndUpdate(g.offset(i, 0, 0), Blocks.IRON_BLOCK.defaultBlockState());
            if (Math.abs(i) <= 1) level.setBlockAndUpdate(g.offset(i, 1, 0), Blocks.LIGHT_GRAY_STAINED_GLASS.defaultBlockState());
        }
        level.setBlockAndUpdate(g.offset(-4, 0, 0), Blocks.MAGMA_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(g.offset(2, 0, 1), Blocks.IRON_BARS.defaultBlockState());
        level.setBlockAndUpdate(g.offset(-2, 0, -1), Blocks.IRON_BARS.defaultBlockState());
        level.setBlockAndUpdate(g.offset(3, 1, 0), Blocks.REDSTONE_LAMP.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        BlockPos chest = g.offset(0, 0, 1);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, net.minecraft.core.Direction.SOUTH));
        if (level.getBlockEntity(chest) instanceof ChestBlockEntity c) {
            int slot = 0;
            for (var e : VoidRules.derelictLoot(ring, r).entrySet())
                c.setItem(slot++ * 3 % 27, stack(e.getKey(), e.getValue()));
        }
        return g;
    }

    static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), count);
    }

    // ---- once a second -----------------------------------------------------------------------------------------

    static void second(MinecraftServer server) {
        long now = server.getTickCount();
        var it = running.get().entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ServerLevel level = Jumps.level(server, e.getKey());
            if (level == null || now >= e.getValue().ends()) {
                if (level != null) tell(level, null, "voyage.event.over." + e.getValue().event().id);
                it.remove();
                continue;
            }
            long sec = now / 20;
            switch (e.getValue().event()) {
                case METEOR_SHOWER -> {
                    if (sec % VoidRules.METEOR_EVERY == 0) for (ServerPlayer p : level.players()) meteor(level, p);
                }
                case ION_STORM -> {
                    if (sec % VoidRules.ION_EVERY == 0)
                        for (ServerPlayer p : level.players())
                            if (p.getVehicle() instanceof ShipEntity s && !(s instanceof CorsairEntity) && s.getY() >= VoidRules.ION_ALTITUDE) ion(level, s);
                }
                default -> {}
            }
        }
    }

    /** A stone burns down near a player and leaves raw ore where it lands. It hurts what it hits, never the ground. */
    static void meteor(ServerLevel level, ServerPlayer p) {
        Random r = random(level);
        int x = p.getBlockX() + r.nextInt(61) - 30, z = p.getBlockZ() + r.nextInt(61) - 30;
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        if (g.getY() <= level.getMinBuildHeight() + 1) return;
        for (int i = 0; i < 24; i++)
            level.sendParticles(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, x + 0.5 + i * 0.4, g.getY() + 1 + i * 1.2, z + 0.5, 2, 0.2, 0.2, 0.2, 0.01);
        level.explode(null, x + 0.5, g.getY() + 0.5, z + 0.5, 1.5f, Level.ExplosionInteraction.NONE);
        for (var e : VoidRules.meteorLoot(r).entrySet()) {
            var item = new net.minecraft.world.entity.item.ItemEntity(level, x + 0.5, g.getY() + 1, z + 0.5, stack(e.getKey(), e.getValue()));
            level.addFreshEntity(item);
        }
    }

    /** A crack of the ion storm hits a ship flying high. */
    static void ion(ServerLevel level, ShipEntity s) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(s.getX() + 2, s.getY() + 1, s.getZ() + 2);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        s.hurt(level.damageSources().lightningBolt(), VoidRules.ION_DAMAGE);
    }

    // ---- Corsairs ---------------------------------------------------------------------------------------------

    /** Once a minute for each player: Corsairs may find a pilot flying on a planet, away from their beacon. */
    static void corsairMinute(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship) || ship.crippled() || ship.getControllingPassenger() != p) return;
        Optional<Planet> planet = Planets.at(p.level());
        if (planet.isEmpty()) return;
        if (Errands.patrolled(p)) return; // an empire's patrol is about
        Random r = random(p.serverLevel());
        if (r.nextDouble() >= VoidRules.corsairChance(planet.get().ring(), ship.stats().found())) return;
        Optional<BlockPos> beacon = Voyage.Data.get(p.server).beacon(p.getUUID(), Planets.dim(p.level()));
        if (beacon.isPresent() && beacon.get().distSqr(p.blockPosition()) < (double) VoidRules.BEACON_SAFE * VoidRules.BEACON_SAFE) return;
        // Pilots flying together meet a bigger pack, one more for each more ship (never past four).
        java.util.Set<ShipEntity> ships = new java.util.HashSet<>();
        for (ServerPlayer o : p.serverLevel().players())
            if (o.getVehicle() instanceof ShipEntity s && !(s instanceof CorsairEntity) && !s.crippled() && o.distanceTo(p) <= VoidRules.GROUP_RANGE) ships.add(s);
        int n = Math.max(1, ships.size()) + (ship.design().paired() ? 1 : 0); // a pair of guns does two ships' work, and brings as many
        corsairs(p, VoidRules.corsairPack(Deeds.rankAround(p), n, r), false, null, RaidRules.budget(n));
    }

    /** How tough ships met here are ({@link PlaceStrength}): by the star, and by how many stars the empire they are of holds (null for raiders). */
    public static int strength(ServerLevel level, Vec3 at, @Nullable String empire) {
        var g = Galaxies.galaxy(level.getServer());
        var star = dev.primordia.neoforge.voyage.space.Deep.systemOf(level, at).or(() -> Landings.star(level.getServer(), Planets.dim(level)))
                .orElseGet(() -> g.role(Planets.at(level).map(dev.primordia.core.voyage.Planet::starRole).orElse(dev.primordia.core.galaxy.Star.Role.HOME)));
        return strength(level.getServer(), star, empire);
    }

    /** How tough the ships met at a star are for whoever sets out for it: those of the empire that holds it, or raiders. */
    public static int strength(MinecraftServer server, dev.primordia.core.galaxy.Star star) {
        return strength(server, star, EmpireRealms.empireAt(server, star.address()).orElse(null));
    }

    private static int strength(net.minecraft.server.MinecraftServer server, dev.primordia.core.galaxy.Star star, @Nullable String empire) {
        if (empire != null && Empires.get(empire).filter(dev.primordia.core.voyage.Empire::core).isPresent()) return PlaceStrength.GLOAM;
        int step = PlaceStrength.step(star.distance(Galaxies.galaxy(server).home()), empire == null ? 0 : dev.primordia.core.galaxy.EmpireLand.of(EmpireRealms.land(server), empire).size());
        return empire != null && HqFights.home(server, star.address(), empire) ? Math.min(PlaceStrength.MOST, step + 1) : step; // a headquarters is the strongest place an empire has
    }

    public static int forTestsStrength(net.minecraft.server.MinecraftServer server, dev.primordia.core.galaxy.Star star, @Nullable String empire) {
        return strength(server, star, empire);
    }

    /** Corsairs come out of the sky behind a player. */
    public static int spawnCorsairs(ServerPlayer p, int n) {
        return spawnCorsairs(p, n, false);
    }

    /** As above, or the Gloam's own ships, which fight the same. */
    static int spawnCorsairs(ServerPlayer p, int n, boolean gloam) {
        return corsairs(p, n, gloam, null).size();
    }

    /** Corsairs come out of the sky behind a player, and go for this first if it is given. */
    static List<CorsairEntity> corsairs(ServerPlayer p, int n, boolean gloam, @Nullable Entity quarry) {
        return corsairs(p, n, gloam, quarry, Integer.MAX_VALUE);
    }

    /** As above, within a threat budget ({@link RaidRules#budget}): heavier kinds take more of it. */
    static List<CorsairEntity> corsairs(ServerPlayer p, int n, boolean gloam, @Nullable Entity quarry, int budget) {
        ServerLevel level = p.serverLevel();
        Random r = random(level);
        List<CorsairEntity> out = new java.util.ArrayList<>();
        int made = 0;
        List<ShipKind> kinds = RaidRules.withinBudget(gloam ? RaidRules.flyingPack(n, false) : RaidRules.flyingPack(n, carriesSpice(p)), budget);
        n = kinds.size();
        double first = r.nextDouble() * Math.PI * 2; // from all round, never two from one place
        for (int i = 0; i < n; i++) {
            CorsairEntity c = CORSAIR.get().create(level);
            if (c == null) continue;
            double a = SpacingRules.angle(first, i, n);
            c.moveTo(p.getX() + Math.cos(a) * 36, Math.min(p.getY() + 12, level.getMaxBuildHeight() - 12), p.getZ() + Math.sin(a) * 36, 0, 0);
            c.prey = p.getUUID();
            if (quarry != null) c.quarry = quarry.getUUID();
            c.step = strength(level, p.position(), null);
            c.fly(gloam, kinds.get(i), r);
            level.addFreshEntity(c);
            out.add(c);
            made++;
        }
        if (made > 0) Notify.title(p, Notify.text("voyage.corsair.title"), Notify.text("voyage.corsair.sub"));
        return out;
    }

    /** Whether a player has spice on them, which brings a raider among the Corsairs that find them. */
    static boolean carriesSpice(ServerPlayer p) {
        for (dev.primordia.core.voyage.Spice s : dev.primordia.core.voyage.Spice.values()) if (p.getInventory().countItem(Empires.item(s)) > 0) return true;
        return false;
    }

    /** A pulse: a straight line of light from one to the other, and the hit. */
    static void pulse(ServerLevel level, Entity from, LivingEntity to, ParticleOptions trail, DamageSource source, float damage) {
        Vec3 a = from.position().add(0, 0.6, 0), b = to.position().add(0, to.getBbHeight() / 2, 0);
        trail(level, a, b, trail);
        level.playSound(null, from.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.6f, 1.6f);
        to.hurt(source, damage);
    }

    /** A straight line of light. */
    static void trail(ServerLevel level, Vec3 a, Vec3 b, ParticleOptions trail) {
        Vec3 step = b.subtract(a);
        int n = (int) Math.max(4, step.length() * 2);
        for (int i = 0; i <= n; i++) {
            Vec3 at = a.add(step.scale(i / (double) n));
            Strikes.far(level, trail, at, 1, 0);
        }
    }

    static final DustParticleOptions CHARGE_TRAIL = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.3f), 0.6f);
    static final DustParticleOptions CORSAIR_TRAIL = new DustParticleOptions(new Vector3f(1f, 0.25f, 0.2f), 1.2f);

    /**
     * A Corsair: a raider in a stripped Dart with red trim. It circles its prey at a distance and fires pulses, and
     * gives up after half a minute with nothing in reach. Brought down, it drops fuel and metal; a player's first
     * one also gives up the Ward shield. Corsairs are never saved: they leave with the chunk.
     */
    public static class CorsairEntity extends ShipEntity {
        @Nullable java.util.UUID prey;
        /** What it goes for before its prey while that is in reach: a ship under escort. */
        @Nullable java.util.UUID quarry;
        /** It hunts its prey and nobody else, whoever shoots at it. */
        boolean only;
        private int bored;
        /** It flies by the belt's rules too: its own tank, and a Pulse cannon that cools down ({@link BeltRules}). */
        private int energy = 2 * BeltRules.UNIT;
        private long readyAt;
        private double orbit;
        /** What it circles now, and whether on a strafing run, so those after the same ship spread out round it. */
        @Nullable private LivingEntity circling;
        private boolean passing;

        private boolean gloam;
        /** A Static lance stopped its engines: it gave up its cargo and only wants to get away. */
        private boolean gaveUp;
        /** It has fired at somebody: only a ship that fights teaches a weapon part ({@link dev.primordia.neoforge.progress.SpaceParts}). */
        private boolean fought;

        /** Its engines are stopped: it drops what it carries, as if brought down, and leaves the fight. Once. */
        void giveUp(@Nullable ServerPlayer by) {
            if (gaveUp || !(level() instanceof ServerLevel sl)) return;
            gaveUp = true;
            prey = null;
            quarry = null;
            for (var e : VoidRules.corsairLoot(Voids.random(sl)).entrySet()) spawnAtLocation(stack(e.getKey(), e.getValue()), 0.5f);
            if (carry > 0 && carryItem != null) ColonyThreats.dropCase(sl, position(), carryItem, carry, caseTown); // a raider gives up its stolen spice too
            carry = 0;
            sl.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.VILLAGER_NO, net.minecraft.sounds.SoundSource.HOSTILE, 1f, 0.6f);
            if (by != null) Notify.bar(by, Notify.Tone.NEWS, "voyage.corsair.gave_up");
        }

        public boolean gaveUp() {
            return gaveUp;
        }

        // ---- Adrift, the claim and terms (B1 step 4). None of it is saved: a ship met again later has mended. ----

        /** The tick it went adrift, or -1. */
        private int adriftAt = -1;
        /** It took terms: nothing can hit it until this tick, while it leaves; -1 if it hasn't. */
        private int passageUntil = -1;
        /** Whether it has offered terms for this time adrift or struck. */
        private boolean offered;
        /** Who holds the claim on it (B2 reads it), by team: a town's id, or a player's with no town. */
        final AdriftRules.Claim claim = new AdriftRules.Claim();
        final AdriftRules.Terms terms = new AdriftRules.Terms();
        /** The last player who hit it, who hears its terms. */
        @Nullable private java.util.UUID lastBy;

        /** Whether it can be disabled: never while a colony raid owns it (it gives up its cargo instead). The Gloam's can (design 4.9). */
        public boolean canDisable() {
            return !raiding;
        }

        /** One of the Gloam's that came for a pilot, not for a colony. */
        boolean ofPatrol() { return gloam && corsair() && !raiding; }

        @Override
        public boolean adrift() {
            return adriftAt >= 0;
        }

        /** It struck its colours (its kind strikes, hull under 40%, shield down): it will hear terms. */
        public boolean struck() {
            return stance == ShipMind.Stance.STRIKE;
        }

        /** It took terms and is leaving, and can't be hit. */
        public boolean leaving() {
            return passageUntil >= 0;
        }

        /** The team that holds the claim on it now, if any. */
        public Optional<String> claimHolder() {
            return claim.holder(level().getGameTime());
        }

        boolean enginesOut() {
            return AdriftRules.stopped(kind.shipClass, power().of(ENGINES), knocked(ENGINES));
        }

        // ---- Stopping it: its engines take as many pips as its class, each worn out by hits worth a share of its hull ----

        private static final dev.primordia.core.voyage.ship.PowerSystem ENGINES = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
        /** What its next engine pip has taken, as damage to the hull, and the tick it last took any. */
        private float strained;
        private int strainedAt;
        /** The tick its engines stopped while its party covered it, or -1. */
        private int coveredAt = -1;
        /** Its engines were started again under cover, and wear out sooner now. */
        private boolean patched;

        /** Its engines want the pips it takes to stop a ship of its class, whatever ship it flies. */
        @Override
        public dev.primordia.core.voyage.ship.PowerRules.Sharing powerWanted() {
            var w = super.powerWanted();
            return level().isClientSide || kind == null ? w : w.with(ENGINES, AdriftRules.stopPips(kind.shipClass));
        }

        /** Its reactor feeds those engines besides everything else. */
        @Override
        protected int powerMade() {
            return super.powerMade() + Math.max(0, powerWanted().engines() - super.powerWanted().engines());
        }

        @Override
        protected int mostKnocked(dev.primordia.core.voyage.ship.PowerSystem sys) {
            return sys == ENGINES ? AdriftRules.stopPips(kind.shipClass) : super.mostKnocked(sys);
        }

        /** Only aimed fire and the Static lance stop a ship: a stray hit never takes a pip from its engines. */
        @Override
        protected void strayKnock(dev.primordia.core.voyage.ship.PowerSystem sys) {
            if (sys != ENGINES) super.strayKnock(sys);
        }

        /** Wears its engines by a hit worth this much damage to the hull, which takes out a pip for each share of its hull ({@link dev.primordia.core.voyage.fight.AimRules#pipStrain}). */
        private void strainEngines(float worth, boolean em) {
            float pip = pipStrain();
            strainedAt = tickCount;
            strained += worth;
            while (strained >= pip && knock(ENGINES, em)) strained -= pip;
            strained = Math.min(strained, pip); // with every pip out there is nothing more to wear
        }

        private float pipStrain() {
            float pip = dev.primordia.core.voyage.fight.AimRules.pipStrain(getMaxHealth(), AdriftRules.stopPips(kind.shipClass));
            return patched ? (float) (pip * dev.primordia.core.voyage.fight.AimRules.PATCHED) : pip;
        }

        /** How worn its next engine pip is, 0 to 1. */
        float strain() {
            return enginesOut() ? 0 : Math.min(1, strained / pipStrain());
        }

        /** Whether it is out of the fight: beaten, stopped or getting away. */
        private boolean outOfIt() {
            return adrift() || gaveUp || leaving() || boarded() || stance == ShipMind.Stance.RUN || stance == ShipMind.Stance.STRIKE;
        }

        /** Whether another ship of its party still fights near it: the same side's, with someone to fight. */
        boolean escorted() {
            return !level().getEntitiesOfClass(CorsairEntity.class, getBoundingBox().inflate(AdriftRules.ESCORT_RANGE), c -> c != this && c.isAlive() && c.empire.equals(empire) && c.gloam == gloam
                    && c.distanceTo(this) <= AdriftRules.ESCORT_RANGE && !c.enginesOut() && !c.outOfIt() && c.target() != null).isEmpty();
        }

        /** Engines out and shield empty, it would be adrift but for its party. */
        boolean covered() {
            return coveredAt >= 0 && !adrift() && enginesOut() && !(wardUp() && shieldPool() > 0);
        }

        /** Goes adrift if its engines are out and its shield is empty (4.4), and tells who marked it. Returns whether it is. */
        boolean checkAdrift(@Nullable ServerPlayer by) {
            if (adrift()) return true;
            if (!(level() instanceof ServerLevel sl) || leaving() || gaveUp || isDeadOrDying()
                    || !AdriftRules.adrift(canDisable(), enginesOut(), wardUp() ? shieldPool() : 0, getHealth())) return false;
            if (escorted()) {
                if (coveredAt < 0) {
                    coveredAt = tickCount;
                    if (by != null) Notify.bar(by, Notify.Tone.NEWS, "voyage.adrift.covered", getDisplayName(), AdriftRules.RESTART_SECONDS);
                }
                return false;
            }
            coveredAt = -1;
            adriftAt = tickCount;
            if (ofPatrol() && prey != null && sl.getPlayerByUUID(prey) instanceof ServerPlayer hunted) GloamRaids.patrol(hunted, this);
            stance = ShipMind.Stance.STRIKE;
            charging = 0;
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 40, 1.2, 0.6, 1.2, 0.3);
            sl.playSound(null, blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.2f, 0.7f);
            if (by != null) StarWars.ship(by, empire, dev.primordia.core.voyage.StarMemory.SPARED);
            offerTerms(sl, by, "voyage.adrift.now");
            if (by != null) FightLessons.done(by, FightLessons.Lesson.LANCE);
            return true;
        }

        /** Tells who marked it, who hit it last and the one who stopped it that it will hear terms, with the buttons. */
        void offerTerms(ServerLevel sl, @Nullable ServerPlayer by, String key) {
            if (offered || terms.taken()) return;
            offered = true;
            java.util.Set<ServerPlayer> to = new java.util.LinkedHashSet<>(Marks.markedBy(sl, this));
            if (by != null) to.add(by);
            if (lastBy != null && sl.getPlayerByUUID(lastBy) instanceof ServerPlayer last) to.add(last);
            for (ServerPlayer p : to) {
                if (p.level() != level() || distanceTo(p) > AdriftRules.TERMS_RANGE) continue;
                Notify.chat(p, Notify.Tone.NEWS, key, getDisplayName());
                FightLessons.show(p, FightLessons.Lesson.TERMS);
                p.sendSystemMessage(Component.empty()
                        .append(termsButton("voyage.terms.take", "/terms " + getUUID() + " take", "voyage.terms.take_hover"))
                        .append(Component.literal("  "))
                        .append(termsButton("voyage.terms.leave", "/terms " + getUUID() + " leave", "voyage.terms.leave_hover")));
            }
        }

        /**
         * Cargo for passage (4.6): it pays its whole strongbox to the player's purse, and drops half its cargo in a case
         * only their team may open for a while (W's case rule). Then it leaves, and can't be hit while it does. Once.
         */
        public boolean takeTerms(ServerPlayer p) {
            if (!(level() instanceof ServerLevel sl)) return false;
            if (terms.taken() || leaving() || boarded() || !isAlive() || !(adrift() || struck()) || p.level() != level() || distanceTo(p) > AdriftRules.TERMS_RANGE) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.terms.none");
                return false;
            }
            if (!claim.mayTake(team(p), sl.getGameTime())) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.terms.claimed");
                return false;
            }
            if (!terms.take()) return false;
            FightLessons.done(p, FightLessons.Lesson.TERMS);
            int box = DropRules.strongbox(step(), random(sl));
            // Split between the claiming team's players near the ship (design 4.9), the taker first in line.
            String team = team(p);
            List<ServerPlayer> crew = new ArrayList<>(List.of(p));
            for (ServerPlayer o : sl.players())
                if (o != p && o.isAlive() && distanceTo(o) <= AdriftRules.SHARE_RANGE && team(o).equals(team)) crew.add(o);
            int[] shares = AdriftRules.split(box, crew.size());
            for (int i = 0; i < crew.size(); i++) {
                if (shares[i] > 0) Money.earn(crew.get(i), shares[i], TERMS_REASON);
                if (crew.get(i) != p) Notify.bar(crew.get(i), Notify.Tone.NEWS, "voyage.terms.share", getDisplayName(), Money.text(shares[i]));
            }
            java.util.UUID town = dev.primordia.neoforge.civ.Towns.teamTown(p).map(t -> t.id()).orElse(null);
            for (var e : VoidRules.corsairLoot(Voids.random(sl)).entrySet())
                ColonyThreats.dropCase(sl, position(), stack(e.getKey(), 1).getItem(), AdriftRules.handed(e.getValue()), town);
            if (carry > 0 && carryItem != null) ColonyThreats.dropCase(sl, position(), carryItem, AdriftRules.handed(carry), caseTown);
            carry = 0;
            if (!adrift()) StarWars.ship(p, empire, dev.primordia.core.voyage.StarMemory.SPARED); // one adrift was counted when it stopped
            gaveUp = true; // nothing more to drop, and it fights no more
            prey = null;
            quarry = null;
            adriftAt = -1;
            passageUntil = tickCount + AdriftRules.PASSAGE_SECONDS * 20;
            Notify.chat(p, Notify.Tone.NEWS, "voyage.terms.taken", getDisplayName(), Money.text(box));
            sl.playSound(null, blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.HOSTILE, 1f, 0.6f);
            return true;
        }

        /** The team that does system damage, for the claim: the player's town, else the player. */
        static String team(ServerPlayer p) {
            return dev.primordia.neoforge.civ.Towns.teamTown(p).map(t -> t.id().toString()).orElse(p.getUUID().toString());
        }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            return leaving() || boardedBy != null || super.isInvulnerableTo(source); // nobody destroys a ship people are inside
        }

        // ---- Boarding (B2). Memory-only, as the ship is. ----

        /** The team boarding it now, or null. */
        @Nullable private String boardedBy;
        /** Teams whose boarding it threw back: they can't board it again. */
        private final java.util.Set<String> repelledTeams = new java.util.HashSet<>();

        /** A boarding started: its adrift clock waits and nothing can hit it. */
        void boardedBy(String team) {
            boardedBy = team;
        }

        /** A boarding ended. Thrown back, it mends and leaves, and that team can't board it again. */
        void boardingEnded(String team, boolean repelled) {
            boardedBy = null;
            if (!repelled || !(level() instanceof ServerLevel sl)) return;
            repelledTeams.add(team);
            sl.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 1, getZ(), 40, 1, 0.6, 1, 0.2);
            discard();
        }

        /** Whether a team's boarding of it was thrown back. */
        public boolean repelled(String team) {
            return repelledTeams.contains(team);
        }

        /** Whether a boarding of it is on. */
        public boolean boarded() {
            return boardedBy != null;
        }

        /** Its kind and numbers, from the kind's data file (brief W). Corsairs met while flying are fighters. */
        private ShipKind kind = ShipKind.FIGHTER;
        private NpcShip spec = NpcShips.of(ShipKind.FIGHTER);
        /** Where it flies when it has nobody to hunt, set by the raid it is in; null to climb away. */
        @Nullable Vec3 goal;
        /** Its strength step, for its hull, its shield and the money drop: by the star it was met at and its empire's size ({@link PlaceStrength}). */
        int step;
        /** Ticks its heavy gun has charged for the next shot. */
        int charging;
        /** What its mind chose last (boarding design 4.3), and how far its spool has come while it runs, in seconds. */
        ShipMind.Stance stance = ShipMind.Stance.PRESS;
        int spooled;
        /** Set while a colony raid owns it: the raid decides when it goes, not boredom. */
        boolean raiding;
        /** Spice it stole, which it drops in a case if it is brought down. */
        int carry;
        @Nullable net.minecraft.world.item.Item carryItem;
        /** The town whose spice it carries, who alone may open the case for a while. */
        @Nullable java.util.UUID caseTown;

        public ShipKind kind() {
            return kind;
        }

        public NpcShip spec() {
            return spec;
        }

        public ShipMind.Stance stance() {
            return stance;
        }

        /** The spice it carries, stolen from a colony. */
        public int carry() {
            return carry;
        }

        /** What an empire's ship is for. */
        enum Duty {
            /** An interceptor: it came for one town's ships, and leaves with them. */
            INTERCEPT,
            /** One of a planet's own ships: it circles, and defends. */
            GUARD,
            /** One of another empire's ships, come to raid the planet: an ally the town paid, or an enemy of its owner's. */
            RAID,
            /** A merchant, or another unarmed ship on an errand: it fights nobody. */
            TRADE,
            /** One of a war fleet's or a patrol's on its errand, or one that sees settlers in: it fights whoever fires on them ({@link Errands}). */
            WING
        }

        /** The empire whose ship it is, or "" for a Corsair's and the Gloam's raiders. */
        String empire = "";
        Duty duty = Duty.GUARD;
        /** An Uber Turret fired the last shot at it: brought down that way it leaves nothing, so a turret earns nobody anything. */
        boolean byTurret;
        /** The town an interceptor came for. */
        @Nullable java.util.UUID against;

        /** The empire whose ship it is, or "" if it is a Corsair or a raider of the Gloam. */
        public String empire() {
            return empire;
        }

        /** Whether it is out for anyone it meets: a Corsair, or the Gloam's raider. */
        public boolean corsair() {
            return empire.isEmpty();
        }

        /** Whether it goes for this player's ship, and so whether what fights by itself may fight it for them. */
        public boolean hostileTo(@Nullable ServerPlayer p) {
            return corsair() || p != null && EmpireFleets.fights(this, p);
        }

        /** Whether it is after this very ship: it hunts its pilot, or goes for it as a ship under escort. Not one that was calmed, gave up or lies adrift. */
        boolean hunts(ShipEntity ship, ServerPlayer pilot) {
            return !ShipPowers.calm(this) && !gaveUp && !adrift() && (pilot.getUUID().equals(prey) || ship.getUUID().equals(quarry));
        }

        /** Whether it is an interceptor still in the fight: neither stopped, beaten, leaving nor gone. */
        boolean intercepting() {
            return duty == Duty.INTERCEPT && !corsair() && isAlive() && !isRemoved() && !enginesOut() && !adrift() && !gaveUp && !leaving() && !boarded();
        }

        /** Once a second for an empire's ship: the nearest ship it has a quarrel with, a pilot's or one of their fleet. */
        private void acquire(ServerLevel sl) {
            prey = null;
            quarry = null;
            if (duty == Duty.TRADE) return;
            // Each allied ship takes one interceptor on itself; the rest go for the pilots.
            EmpireShips.AllyShip taker = EmpireShips.takes(this, sl);
            if (taker != null) {
                quarry = taker.getUUID();
                return;
            }
            double best = VoidRules.CORSAIR_LEASH;
            for (ServerPlayer p : sl.players()) {
                if (p.gameMode.isCreative() || p.isSpectator() || !(p.getVehicle() instanceof ShipEntity s) || s.getControllingPassenger() != p || !hostileTo(p)) continue;
                if (!s.crippled() && distanceTo(s) < best) {
                    best = distanceTo(s);
                    prey = p.getUUID();
                    quarry = null;
                }
                if (duty == Duty.INTERCEPT && prey != null) continue;
                for (EmpireShips.AllyShip a : sl.getEntitiesOfClass(EmpireShips.AllyShip.class, getBoundingBox().inflate(best), a -> a.isAlive() && p.getUUID().equals(a.pilot)))
                    if (distanceTo(a) < best) {
                        best = distanceTo(a);
                        quarry = a.getUUID();
                    }
            }
        }

        /** An empire's ship, of a kind, in one of its own yard's designs. Its strength step is set before this. */
        void flyFor(String empireId, dev.primordia.core.voyage.Empire e, ShipKind kind, Duty duty, Random r) {
            MinecraftServer server = java.util.Objects.requireNonNull(level().getServer());
            this.empire = empireId;
            this.duty = duty;
            this.kind = kind;
            this.spec = NpcShips.of(kind);
            var yard = e.core() ? List.<dev.primordia.core.voyage.ship.ShipLayout>of() : EmpireYards.offers(server, empireId, e);
            dress(yard.isEmpty() ? dev.primordia.core.voyage.ship.Yards.gloam(r) : yard.get(kind == ShipKind.MERCHANT ? yard.size() - 1 : 0));
            setCustomName(Notify.text("voyage.fleet." + (duty == Duty.GUARD ? "guard" : duty == Duty.RAID ? "raid" : kind.id), Errands.bare(e)));
            arm();
        }

        /** Picks the ship it flies, as a fighter. */
        void fly(boolean gloam, Random r) {
            fly(gloam, ShipKind.FIGHTER, r);
        }

        /** Picks the ship it flies, for a kind. */
        void fly(boolean gloam, ShipKind kind, Random r) {
            this.kind = kind;
            this.spec = NpcShips.of(kind);
            this.gloam = gloam;
            dress(gloam ? dev.primordia.core.voyage.ship.Yards.gloam(r) : dev.primordia.core.voyage.ship.Yards.corsair(r));
            if (gloam) setCustomName(Notify.text("voyage.corsair.gloam"));
            else if (kind != ShipKind.FIGHTER) setCustomName(Notify.text("voyage.ship_kind." + kind.id));
            arm();
        }

        /** Its hull and its raised Ward shield, by its kind and its owners' strength. */
        void arm() {
            var hp = getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) {
                hp.setBaseValue(kindHull());
                setHealth(kindHull());
            }
            setWard(spec.shield() > 0);
            if (!level().isClientSide) setShieldPool(shieldMax());
            if (!level().isClientSide) sharePower(dev.primordia.core.voyage.ship.PowerRules.standard(powerWanted(), powerMade()));
        }

        /** Takes another strength step, as hurt as it was. */
        void toughen(int step) {
            if (step == this.step) return;
            float hull = getHealth() / Math.max(1, getMaxHealth()), pool = shieldPool() / Math.max(1, shieldMax());
            this.step = step;
            arm();
            setHealth(hull * getMaxHealth());
            setShieldPool(pool * shieldMax());
        }

        /** Its strength step: what the rank there set, and never a beginner's for the Gloam. */
        public int step() {
            return gloam ? PlaceStrength.GLOAM : step;
        }

        /** Its Ward shield's pool: its kind's, by strength, not the module's share of its hull. */
        @Override
        public float shieldMax() {
            return spec == null ? 0 : spec.shieldAt(step());
        }

        /** A raider met in flight shadows its prey's cargo, which it can't take: a player's ship is never robbed. */
        @Nullable
        Entity shadowed() {
            if (kind != ShipKind.RAIDER || raiding || goal != null || prey == null || !(level() instanceof ServerLevel sl)) return null;
            Entity e = sl.getEntity(prey);
            return e != null && e.isAlive() && e.level() == level() && distanceTo(e) < VoidRules.CORSAIR_LEASH ? e : null;
        }

        /** Its hull, by its kind and its owners' strength. */
        public float kindHull() {
            return spec.hullAt(step());
        }

        public CorsairEntity(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
            orbit = level.getRandom().nextDouble() * Math.PI * 2;
        }

        @Override
        public void onAddedToLevel() {
            super.onAddedToLevel();
            var hp = getAttribute(Attributes.MAX_HEALTH);
            if (hp != null && hp.getBaseValue() != kindHull()) arm();
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand) {
            if (level().isClientSide) return adrift() ? InteractionResult.SUCCESS : InteractionResult.PASS;
            // An adrift ship is boarded by holding use on it (B2): its bay door on the ground, by hand in the Deep or the air.
            return hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && Boarding.use(sp, this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }

        @Nullable
        @Override
        public LivingEntity getControllingPassenger() {
            return null;
        }

        @Override
        protected boolean canAddPassenger(Entity passenger) {
            return false;
        }

        /** What it hunts: its prey's ship if they fly, else its prey, else any pilot near. */
        @Nullable
        LivingEntity target() {
            if (!(level() instanceof ServerLevel sl) || ShipPowers.calm(this) || gaveUp || adrift() || !spec.goesFor(NpcShip.Target.SHIPS)) return null;
            if (quarry != null) {
                Entity q = sl.getEntity(quarry);
                if (q instanceof LivingEntity l && l.isAlive() && distanceTo(q) <= VoidRules.CORSAIR_LEASH) return l;
                quarry = null;
            }
            if (!corsair()) { // an empire's ship chooses once a second, by its empire's quarrels, and only ever a ship
                Entity p = prey == null ? null : sl.getEntity(prey);
                return p != null && p.getVehicle() instanceof ShipEntity s && !s.crippled() && s.isAlive() && distanceTo(s) <= VoidRules.CORSAIR_LEASH ? s : null;
            }
            Entity p = prey == null ? null : sl.getEntity(prey);
            if (p == null || !p.isAlive() || p.level() != level() || distanceTo(p) > VoidRules.CORSAIR_LEASH) {
                p = null;
                if (!only) for (ServerPlayer pl : sl.players())
                    if (pl.getVehicle() instanceof ShipEntity s && !s.crippled() && !(s instanceof CorsairEntity) && distanceTo(pl) < VoidRules.CORSAIR_LEASH && !pl.isCreative()) {
                        p = pl;
                        prey = pl.getUUID();
                        break;
                    }
            }
            if (p == null) return null;
            if (p.getVehicle() instanceof ShipEntity s) return s.crippled() ? null : s; // it is beaten: they break off
            return p instanceof LivingEntity l && !(p instanceof Player pl && (pl.isCreative() || pl.isSpectator())) ? l : null;
        }

        @Override
        public void travel(Vec3 input) {
            if (level().isClientSide || !isAlive()) return;
            circling = null;
            if (adrift() || leaving()) {
                // Adrift it stops; over a planet it settles as a hulk does, in the Deep or with boarders inside it hangs where it is (4.4).
                // With terms taken it climbs away under its own power.
                Vec3 d = leaving() ? new Vec3(0, 0.5, 0).add(Vec3.directionFromRotation(0, getYRot()).scale(0.4))
                        : Planets.at(level()).isPresent() && !boarded() ? new Vec3(0, -0.15, 0) : Vec3.ZERO;
                setDeltaMovement(getDeltaMovement().lerp(d, 0.1));
                move(MoverType.SELF, getDeltaMovement());
                return;
            }
            LivingEntity t = target();
            Vec3 want;
            // Knocked-out engines slow it, and with them all out it drifts where it is (P4).
            double fast = 0.55 * spec.speed() * Math.max(0, powered().speed());
            if (enginesOut())
                fast = 0;
            if (t != null && !raiding && (stance == ShipMind.Stance.RUN || stance == ShipMind.Stance.MEND || stance == ShipMind.Stance.STRIKE)) {
                Vec3 away = position().subtract(t.position());
                double far = stance == ShipMind.Stance.MEND ? ShipMind.MEND_RANGE : stance == ShipMind.Stance.RUN ? 200 : 0;
                Vec3 d = away.length() < far ? away.normalize().scale(fast).add(0, stance == ShipMind.Stance.RUN ? 0.2 : 0, 0) : Vec3.ZERO;
                setDeltaMovement(getDeltaMovement().lerp(Spacing.steer(this, d, fast, t), 0.1));
                move(MoverType.SELF, getDeltaMovement());
                return;
            }
            Entity shadowed = t == null ? shadowed() : null;
            Vec3 shadow = shadowed == null ? null : shadowed.position().add(8, 10, 8);
            Vec3 to = goal != null ? goal : shadow;
            if (t == null && to != null) {
                Vec3 d = to.subtract(position());
                // A merchant keeps to its timetable, so everyone sees it in the same place.
                want = d.length() < 1 ? Vec3.ZERO : d.normalize().scale(Math.min(duty == Duty.TRADE && !corsair() ? 3 : fast, d.length() * 0.1));
                if (!corsair() && d.horizontalDistanceSqr() > 1) {
                    setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
                    yBodyRot = getYRot();
                }
            } else if (t == null) want = new Vec3(0, fast > 0 ? 0.4 : 0, 0); // nothing to hunt: climb away, unless its engines are stopped
            else {
                boolean pass = stance == ShipMind.Stance.PASS; // a fighter's strafing run: wider and faster
                circling = t;
                passing = pass;
                double least = VoidRules.CORSAIR_ORBIT * (pass ? 1.5 : 1);
                // Those after the same ship share one circle: the oldest leads and the rest keep even places behind it.
                List<CorsairEntity> pack = level().getEntitiesOfClass(CorsairEntity.class, t.getBoundingBox().inflate(VoidRules.CORSAIR_LEASH), c -> c.circling == t && c.passing == pass && c.isAlive());
                pack.sort(java.util.Comparator.comparingInt(Entity::getId));
                double r = Math.max(least, Math.min(SpacingRules.ring(least, pack.size(), SpacingRules.clear(Spacing.half(this), Spacing.half(this))), VoidRules.CORSAIR_RANGE * 0.8));
                int slot = pack.indexOf(this);
                orbit = slot > 0 ? SpacingRules.angle(pack.get(0).orbit, slot, pack.size()) : orbit + (pass ? 0.05 : 0.03) * least / r;
                Vec3 spot = t.position().add(Math.cos(orbit) * r, 6, Math.sin(orbit) * r);
                Vec3 d = spot.subtract(position());
                want = d.length() < 1 ? Vec3.ZERO : d.normalize().scale(Math.min(fast, d.length() * 0.1));
                Vec3 face = t.position().subtract(position());
                setYRot((float) (Math.toDegrees(Math.atan2(-face.x, face.z))));
                yBodyRot = getYRot();
            }
            if (duty != Duty.TRADE || corsair()) want = Spacing.steer(this, want, fast, t); // a merchant keeps to its lane, and others go round it
            if (getY() >= dev.primordia.core.voyage.VoyageRules.ceiling(level().getMaxBuildHeight()) && want.y > 0) want = new Vec3(want.x, 0, want.z);
            setDeltaMovement(getDeltaMovement().lerp(want, 0.1));
            move(MoverType.SELF, getDeltaMovement());
        }

        @Override
        public void tick() {
            super.tick();
            if (level().isClientSide || !(level() instanceof ServerLevel sl)) return;
            LivingEntity t = target();
            boolean armed = running().of(dev.primordia.core.voyage.ship.PowerSystem.WEAPONS) > 0 || power().of(dev.primordia.core.voyage.ship.PowerSystem.WEAPONS) == 0;
            boolean can = t != null && armed && ShipMind.fires(stance) && distanceTo(t) <= VoidRules.CORSAIR_RANGE && hasLineOfSight(t)
                    && BeltRules.refusal(ShipPart.PULSE_CANNON, true, energy, sl.getGameTime(), readyAt).isEmpty();
            // A heavy gun charges where all can see before it fires, so a pilot can break away (design 4.8).
            if (!can) charging = 0;
            else if (spec.windupTicks() > 0 && charging < spec.windupTicks()) {
                if (charging++ % 4 == 0) {
                    trail(sl, position().add(0, 0.6, 0), t.position().add(0, t.getBbHeight() / 2, 0), CHARGE_TRAIL);
                    if (charging == 1) sl.playSound(null, blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.2f, 1.4f);
                }
                can = false;
            }
            if (can) {
                charging = 0;
                fought = true;
                energy -= BeltRules.tool(ShipPart.PULSE_CANNON).energy();
                readyAt = sl.getGameTime() + spec.fireTicks() - spec.windupTicks(); // the charge is part of the time between shots, as the kind's file and FightModel count it
                if (random.nextDouble() < spec.accuracy()) {
                    float before = t.getHealth();
                    pulse(sl, this, t, CORSAIR_TRAIL, new ShipShot(sl.damageSources().mobAttack(this), ShipPart.PULSE_CANNON), spec.damage());
                    // A hit that got past the shield may take a pip from the Weapons or the Shield, never the Engines or Drive.
                    if (t instanceof ShipEntity ship && t.getHealth() < before && random.nextDouble() < ShipMind.AIM_CHANCE)
                        ship.knock(ShipMind.aimAt(Voids.random(sl)));
                } else sl.sendParticles(ParticleTypes.SMOKE, t.getX() + 2, t.getY() + 2, t.getZ() + 2, 6, 0.4, 0.4, 0.4, 0.02);
            }
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            if (source.getEntity() != null) byTurret = false;
            int was = knockedPips();
            boolean hit = fight(source, amount);
            if (hit && source.getEntity() instanceof ServerPlayer by) {
                if (!corsair()) {
                    EmpireFleets.struck(this, by);
                    Voyage.town(by).ifPresent(t -> Errands.struck(this, t.id())); // words alone don't count
                }
                lastBy = by.getUUID();
                int now = knockedPips();
                if (now > was) claim.hit(team(by), now - was, level().getGameTime()); // the claim counts system damage
                checkAdrift(by);
            }
            return hit;
        }

        private int knockedPips() {
            int n = 0;
            for (var sys : dev.primordia.core.voyage.ship.PowerSystem.values()) n += knocked(sys);
            return n;
        }

        private boolean fight(DamageSource source, float amount) {
            // Aimed fire (4.2): at a system, a hit past the shield does half to the hull and always takes a pip from it, but for the
            // engines, which wear out a pip at a time. A raised shield stops all of it, the lance's bolt too.
            var aim = Marks.aimOf(source.getEntity(), this);
            var sys = aim.system().orElse(null);
            if (source instanceof ShipShot shot && dev.primordia.core.voyage.ship.Combat.kind(shot.weapon) == dev.primordia.core.voyage.ship.Combat.Kind.EM) {
                if (isInvulnerableTo(source) || isDeadOrDying() || !(level() instanceof ServerLevel sl)) return false;
                if (source.getEntity() != null && ShipTools.spared(sl.getServer(), this, source.getEntity()) || shieldStops(source)) return false;
                int bolts = dev.primordia.core.voyage.ship.Combat.pips(amount);
                lastHit = tickCount; // its shield and its engines wait for a quiet spell from this too, or nobody could stop it with a lance
                if (sys == null || sys == ENGINES) strainEngines(bolts * dev.primordia.core.voyage.fight.AimRules.LANCE_STRAIN, true);
                else for (int i = 0; i < bolts; i++) knock(sys, true); // any other system loses a pip to each
                ShipTools.lanced(sl, this, source);
                return true;
            }
            float was = getHealth();
            boolean hit = super.hurt(source, sys == null ? amount : dev.primordia.core.voyage.fight.AimRules.hull(amount, aim));
            if (hit && sys != null && getHealth() < was && isAlive()) {
                if (sys == ENGINES) strainEngines((float) ((was - getHealth()) / dev.primordia.core.voyage.fight.AimRules.HULL_SHARE), false);
                else knock(sys);
            }
            if (hit && stance == ShipMind.Stance.RUN) spooled = ShipMind.spoolAfterHit(spooled); // a hit sets a spool back by half (P3)
            return hit;
        }

        /** An AI ship mends a knocked pip only once it has been quiet a while (4.2). */
        @Override
        void mendKnocks(boolean engineRoom, boolean station, int crew) {
            if (adrift()) delayKnocks(20); // adrift, nothing mends until its time is up
            else if (tickCount - lastHit < dev.primordia.core.voyage.fight.AimRules.QUIET_SECONDS * 20) delayKnocks(20);
            else super.mendKnocks(engineRoom, station, crew);
        }

        /** Its mind: a stance every two seconds, pips to what the stance wants, a raised shield that refills, a run. */
        void think(ServerLevel level) {
            var SH = dev.primordia.core.voyage.ship.PowerSystem.SHIELD;
            var WE = dev.primordia.core.voyage.ship.PowerSystem.WEAPONS;
            var DR = dev.primordia.core.voyage.ship.PowerSystem.DRIVE;
            if (leaving() && tickCount >= passageUntil || adrift() && !boarded() && AdriftRules.over(tickCount - adriftAt)) {
                // Its passage is over, or its time adrift: it mends and jumps away.
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 1, getZ(), 40, 1, 0.6, 1, 0.2);
                discard();
                return;
            }
            if (adrift()) {
                if (boarded()) adriftAt += 20; // while it is boarded its adrift clock waits
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 6, 1, 0.5, 1, 0.2);
                return;
            }
            if (leaving()) return;
            // A raised shield refills once it has been quiet, if its Shield system has a pip (4.2).
            if (wardUp() && tickCount - lastHit >= dev.primordia.core.voyage.ship.Combat.SHIELD_CALM_SECONDS * 20 && running().of(SH) > 0 && shieldPool() < shieldMax())
                setShieldPool(shieldPool() + dev.primordia.core.voyage.ship.Combat.refill(shieldMax(), 1, 0));
            if (stance == ShipMind.Stance.RUN && running().of(DR) > 0 && ++spooled >= ShipMind.SPOOL_SECONDS) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 1, getZ(), 40, 1, 0.6, 1, 0.2);
                discard(); // it jumped away, with its loot
                return;
            }
            if ((tickCount + getId()) / 20 % ShipMind.THINK_SECONDS != 0) return;
            LivingEntity t = target();
            boolean friends = !level.getEntitiesOfClass(CorsairEntity.class, getBoundingBox().inflate(32), c -> c != this && c.isAlive()).isEmpty();
            var seen = new ShipMind.Seen(getHealth() / getMaxHealth(), shieldMax() <= 0 ? 1 : shieldPool() / shieldMax(), shieldMax() > 0,
                    power().of(WE) > 0 && running().of(WE) == 0, running().of(DR) == 0, t != null, friends, false);
            ShipMind.Stance next = ShipMind.stance(spec, seen);
            if (raiding && (next == ShipMind.Stance.RUN || next == ShipMind.Stance.STRIKE)) next = ShipMind.Stance.PRESS; // a colony raid decides when its ships go
            else if (stance == ShipMind.Stance.STRIKE) next = ShipMind.Stance.STRIKE; // colours once struck stay struck: its shield refilling doesn't send it back into the fight
            if (next != ShipMind.Stance.RUN) spooled = 0;
            stance = next;
            favour(ShipMind.favours(next));
            if (next == ShipMind.Stance.STRIKE) offerTerms(level, null, "voyage.adrift.struck"); // struck: it will hear terms
        }

        /** Moves one spare pip to a system, from whichever has the most, if the ship can have that sharing. */
        void favour(dev.primordia.core.voyage.ship.PowerSystem to) {
            var s = power();
            dev.primordia.core.voyage.ship.PowerSystem from = null;
            for (var sys : dev.primordia.core.voyage.ship.PowerSystem.values())
                if (sys != to && sys != ENGINES && s.of(sys) > 0 && (from == null || s.of(sys) > s.of(from))) from = sys;
            if (from != null && powerWanted().of(to) > s.of(to)) sharePower(s.with(from, s.of(from) - 1).with(to, s.of(to) + 1));
        }

        @Override
        protected void onSecond(ServerLevel level) {
            if (!corsair()) acquire(level);
            if (raiding && kind == ShipKind.RAIDER) for (ServerPlayer p : level.players())
                if (p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p && distanceTo(p) <= VoidRules.CORSAIR_LEASH) FightLessons.show(p, FightLessons.Lesson.RAID);
            checkAdrift(null);
            // Covered by its party, its engines start again; left alone a while, what wore at them is mended.
            if (coveredAt >= 0 && !(enginesOut() && escorted())) coveredAt = -1;
            else if (coveredAt >= 0 && AdriftRules.restarts(tickCount - coveredAt)) {
                coveredAt = -1;
                fix(ENGINES);
                patched = true;
                strained = 0;
            }
            if (tickCount - strainedAt >= dev.primordia.core.voyage.fight.AimRules.QUIET_SECONDS * 20) strained = 0;
            think(level);
            if (isRemoved()) return;
            // Its reactor keeps its gun fed: a long fight (a flagship's is five minutes) never runs its tank dry.
            energy = Math.min(2 * BeltRules.UNIT, energy + BeltRules.tool(ShipPart.PULSE_CANNON).energy());
            if (raiding || adrift() || leaving() || !corsair()) bored = 0; // an empire's ship goes when its fleet says so
            else if (target() == null && shadowed() == null) {
                if (++bored > VoidRules.CORSAIR_PATIENCE) discard();
            } else bored = 0;
        }

        @Override
        public void die(DamageSource source) {
            if (level() instanceof ServerLevel sl && !isRemoved() && !dead) {
                sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 3, 0.8, 0.4, 0.8, 0);
                if (!gaveUp && !byTurret) for (var e : VoidRules.corsairLoot(Voids.random(sl)).entrySet()) spawnAtLocation(stack(e.getKey(), e.getValue()), 0.5f); // a Corsair that gave up has nothing left
                if (carry > 0 && source.getEntity() instanceof ServerPlayer p) FightLessons.done(p, FightLessons.Lesson.RAID);
                if (carry > 0 && carryItem != null) ColonyThreats.dropCase(sl, position(), carryItem, carry, caseTown);
                ServerPlayer by = source.getEntity() instanceof ServerPlayer sp ? sp : null;
                if (duty == Duty.TRADE && !corsair()) EmpireFleets.merchantLost(this);
                if (by != null) {
                    if (!corsair()) StarWars.ship(by, empire, (adrift() || gaveUp ? -dev.primordia.core.voyage.StarMemory.SPARED : 0) + dev.primordia.core.voyage.StarMemory.SUNK);
                    if (corsair()) downed(by);
                    else EmpireFleets.downed(this, by);
                    dropMoney(sl, this, kind, step(), by);
                    if (fought) dev.primordia.neoforge.progress.SpaceParts.fromShip(by);
                    Hulks.beaten(sl, this, gloam, by);
                    if (ofPatrol()) GloamRaids.patrol(by, this);
                    Shelves.beat(by, this, corsair() ? "" : empire);
                }
            }
            super.die(source);
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {}

        @Override
        public void readAdditionalSaveData(CompoundTag tag) {}
    }

    /** The purse reason for a strongbox handed over for passage. */
    public static final String TERMS_REASON = "ship_terms";

    /** A small clickable word in chat that runs a command. */
    static net.minecraft.network.chat.MutableComponent termsButton(String key, String command, String hoverKey) {
        return Component.literal("[").append(Notify.text(key)).append("]").withStyle(net.minecraft.network.chat.Style.EMPTY
                .withColor(net.minecraft.ChatFormatting.AQUA)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Notify.text(hoverKey))));
    }

    /** {@code /terms <ship> take|leave}: what the buttons on an adrift or struck ship's offer run. Any player. */
    static int terms(ServerPlayer p, String id, boolean take) {
        java.util.UUID u;
        try {
            u = java.util.UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return 0;
        }
        if (!(p.serverLevel().getEntity(u) instanceof CorsairEntity c) || !c.isAlive()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.terms.gone");
            return 0;
        }
        if (!take) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.terms.left");
            return 1;
        }
        return c.takeTerms(p) ? 1 : 0;
    }

    /** Whether boarding is on (B2 reads it); off, an adrift ship only offers terms. */
    public static boolean boarding() {
        try {
            return dev.primordia.neoforge.PrimordiaConfig.BOARDING.get();
        } catch (IllegalStateException e) {
            return true; // the config isn't loaded (tests)
        }
    }

    /** Set by tests in place of each kind's chance of a money drop, or null. */
    @Nullable public static Double forTestsDropChance;

    /**
     * Spore's money drop: a downed ship sometimes pays a little money, sized by its owners' strength step, to whoever
     * brought it down (the player its items and hulk go to). Returns what it paid.
     */
    static int dropMoney(ServerLevel level, ShipEntity ship, ShipKind kind, int step, ServerPlayer by) {
        Random r = random(level);
        int n = forTestsDropChance != null ? DropRules.roll(kind, step, forTestsDropChance, r) : DropRules.roll(kind, step, r);
        if (n <= 0) return 0;
        Money.earn(by, n, DropRules.REASON);
        Notify.bar(by, Notify.Tone.NEWS, "voyage.ship_drop", Money.text(n));
        level.sendParticles(ParticleTypes.WAX_ON, ship.getX(), ship.getY() + 0.5, ship.getZ(), 12, 0.6, 0.4, 0.6, 0.1);
        return n;
    }

    /** A player brought a Corsair down: the first one gives up its Ward shield. */
    static void downed(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.drives(p.getUUID()).contains(VoidRules.CORSAIR_FIND)) {
            Notify.bar(p, Notify.Tone.NEWS, "voyage.corsair.down");
            return;
        }
        d.addDrive(p.getUUID(), VoidRules.CORSAIR_FIND);
        Notify.toast(p, "voyage.toast.ward");
        Notify.chat(p, Notify.Tone.NEWS, "voyage.corsair.first");
        dev.primordia.neoforge.progress.Progression.giveDna(p, 50, "first corsair");
    }

    // ---- Folds ------------------------------------------------------------------------------------------------

    /** A fold in space: a ring of light in the sky. A piloted ship that flies into it is thrown to another planet. */
    public static class FoldEntity extends Entity {
        int life = VoidRules.Event.FOLD.seconds * 20;

        public FoldEntity(EntityType<?> type, Level level) {
            super(type, level);
            noPhysics = true;
        }

        @Override
        protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {}

        @Override
        public boolean isNoGravity() {
            return true;
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel sl)) return;
            if (--life <= 0) {
                discard();
                return;
            }
            if (tickCount % 4 == 0) {
                double spin = tickCount * 0.15;
                for (int i = 0; i < 16; i++) {
                    double a = spin + i * Math.PI / 8;
                    sl.sendParticles(i % 2 == 0 ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                            getX() + Math.cos(a) * 2.5, getY() + 1.5 + Math.sin(a) * 2.5, getZ(), 1, 0, 0, 0, 0);
                }
            }
            if (tickCount % 10 == 0) for (ShipEntity s : sl.getEntitiesOfClass(ShipEntity.class, getBoundingBox().inflate(VoidRules.FOLD_REACH),
                    s -> !(s instanceof CorsairEntity))) {
                if (s.getControllingPassenger() instanceof ServerPlayer pilot) {
                    String here = Planets.entryAt(sl).map(Map.Entry::getKey).orElse("");
                    Optional<String> to = VoidRules.foldTarget(Planets.all(), here, Voids.random(sl));
                    if (to.isPresent() && Jumps.jump(pilot, to.get(), true)) {
                        Notify.chat(pilot, Notify.Tone.NEWS, "voyage.event.fold_through");
                        discard();
                        return;
                    }
                }
            }
        }

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {}

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {}
    }

    // ---- the Survey scanner ------------------------------------------------------------------------------------

    /**
     * The scanner puts the places round the ship on its consoles, and reads one creature near it that isn't in the crew member's
     * journal yet. False if there is neither.
     */
    static boolean scan(ServerLevel level, ShipEntity ship, ServerPlayer pilot) {
        if (StoryFlights.scan(pilot, dev.primordia.core.voyage.FirstFlights.SCANNER)) return true;
        int places = Charted.scan(pilot, ship);
        if (places > 0) {
            Notify.bar(pilot, Notify.Tone.NEWS, "voyage.tool.scan.places", places);
            return true;
        }
        var here = Planets.entryAt(level);
        if (here.isEmpty()) {
            Notify.bar(pilot, Notify.Tone.NOTE, "voyage.life.lens.home");
            return false;
        }
        var firsts = PlanetLife.firsts(pilot, here.get().getKey());
        for (var c : level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                ship.getBoundingBox().inflate(VoidRules.SCANNER_RANGE * ship.powered().range()
                        * dev.primordia.core.voyage.ship.CrewWork.sees(Berths.pips(ship, dev.primordia.core.voyage.ship.CrewWork.Job.LOOKOUT))), c -> c.isAlive() && !c.isTame() && c.genome().isPresent())) {
            String species = c.genome().get().id().toString();
            if (firsts.contains(SurveyRules.SPECIES + species) || PlanetLife.isApex(c)) continue;
            if (!PlanetLife.species(level, here.get().getValue()).stream().anyMatch(g -> g.id().toString().equals(species))) continue;
            PlanetLife.survey(pilot, here.get().getKey(), here.get().getValue(), c);
            return true;
        }
        Notify.bar(pilot, Notify.Tone.NOTE, "voyage.tool.scan.nothing");
        return false;
    }

    // ---- /primordia space (test commands) ---------------------------------------------------------------------

    /** Every space test command, one line each, for the cheat sheet and {@code /primordia space help}. */
    public static final List<String[]> HELP = List.of(
            new String[]{"space ready", "finish Civilization, place your Launch Pad here and build a Dart with a full tank"},
            new String[]{"space energy <n>", "set your ship's energy (space fuel does the same)"},
            new String[]{"space unlock", "unlock the level 2 and 3 drives, the Ward shield and the Hauler finds"},
            new String[]{"space waymarks", "give your town every planet's Waymark mark"},
            new String[]{"space tp <planet|home>", "fly there now (your ship comes too if you pilot it)"},
            new String[]{"space corsairs [n]", "Corsairs attack you now"},
            new String[]{"space hulk [gloam]", "a Corsair's or a Gloam ship's hulk is left beside you"},
            new String[]{"space event <derelict|meteor_shower|ion_storm|fold>", "start an event where you are"},
            new String[]{"space chart", "open the galaxy map (pilot your ship first)"},
            new String[]{"space galaxy info", "the galaxy's size, where you are in it and what your team has charted"},
            new String[]{"space galaxy reveal [radius]", "chart every star this far round you (default 60; no DNA, no credit)"},
            new String[]{"space planet test", "make the test planet while the server runs, and go there (your ship comes too if you pilot it)"},
            new String[]{"space planet unload|prune|drop", "close the test planet; also throw away its untouched chunks; or forget it altogether"},
            new String[]{"space help", "this list"});

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("terms").then(Commands.argument("ship", StringArgumentType.word())
                .then(Commands.literal("take").executes(c -> terms(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "ship"), true)))
                .then(Commands.literal("leave").executes(c -> terms(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "ship"), false)))));
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("space")
                        .then(Commands.literal("help").executes(c -> {
                            for (String[] h : HELP) c.getSource().sendSuccess(() -> Component.literal("/primordia " + h[0] + "  " + h[1]), false);
                            for (String[] h : Climates.HELP) c.getSource().sendSuccess(() -> Component.literal("/primordia " + h[0] + "  " + h[1]), false);
                            for (String[] h : EmpireCommands.HELP) c.getSource().sendSuccess(() -> Component.literal("/primordia " + h[0] + "  " + h[1]), false);
                            return 1;
                        }))
                        .then(Commands.literal("ready").executes(c -> ready(c.getSource().getPlayerOrException())))
                        .then(Commands.literal("fuel").then(Commands.argument("n", IntegerArgumentType.integer(0, 99)).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            var d = Voyage.Data.get(p.server);
                            var r = d.ship(p.getUUID());
                            if (r.isEmpty()) return fail(c.getSource(), "You have no ship. Try /primordia space ready");
                            d.putShip(r.get().withEnergy(IntegerArgumentType.getInteger(c, "n")));
                            return ok(c.getSource(), "Energy set to " + IntegerArgumentType.getInteger(c, "n"));
                        })))
                        .then(Commands.literal("energy").then(Commands.argument("n", IntegerArgumentType.integer(0, 99)).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            var d = Voyage.Data.get(p.server);
                            var r = d.ship(p.getUUID());
                            if (r.isEmpty()) return fail(c.getSource(), "You have no ship. Try /primordia space ready");
                            d.putShip(r.get().withEnergy(IntegerArgumentType.getInteger(c, "n")));
                            return ok(c.getSource(), "Energy set to " + IntegerArgumentType.getInteger(c, "n"));
                        })))
                        .then(Commands.literal("unlock").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            var d = Voyage.Data.get(p.server);
                            for (String f : List.of("ring2", "ring3", "ring4", "ring5", VoidRules.CORSAIR_FIND)) d.addDrive(p.getUUID(), f);
                            return ok(c.getSource(), "Unlocked the Far, Deep, Rift and Heart drives, the Ark and the Ward shield. Fit them at the pad's Shipyard.");
                        }))
                        .then(Commands.literal("waymarks").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            int n = 0;
                            for (var e2 : Planets.all().entrySet())
                                if (e2.getValue().life() != null && e2.getValue().life().hasWaymark()) {
                                    PlanetLife.forTestsGiveMark(p, e2.getKey());
                                    n++;
                                }
                            int marks = n;
                            return ok(c.getSource(), "Gave " + marks + " Waymark marks. The Kiln is open on the chart.");
                        }))
                        .then(Commands.literal("tp").then(Commands.argument("planet", StringArgumentType.greedyString())
                                .suggests((c, b) -> {
                                    List<String> ids = new ArrayList<>(Planets.all().keySet());
                                    ids.add(PlanetRules.HOME);
                                    return SharedSuggestionProvider.suggest(ids, b);
                                })
                                .executes(c -> tp(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "planet")))))
                        .then(Commands.literal("hulk").executes(c -> hulk(c.getSource(), false)).then(Commands.literal("gloam").executes(c -> hulk(c.getSource(), true))))
                        .then(Commands.literal("corsairs").executes(c -> ok(c.getSource(), spawnCorsairs(c.getSource().getPlayerOrException(), 2) + " Corsairs inbound"))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, 8)).executes(c ->
                                        ok(c.getSource(), spawnCorsairs(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "n")) + " Corsairs inbound"))))
                        .then(Commands.literal("event").then(Commands.argument("event", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(VoidRules.Event.values()).map(v -> v.id), b))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    var ev = VoidRules.Event.byId(StringArgumentType.getString(c, "event"));
                                    if (ev.isEmpty()) return fail(c.getSource(), "Unknown event");
                                    BlockPos g = p.serverLevel().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition());
                                    start(p.serverLevel(), ev.get(), g, p);
                                    return ok(c.getSource(), "Started " + ev.get().id);
                                })))
                        .then(Commands.literal("planet")
                                .then(Commands.literal("test").executes(c -> testPlanet(c.getSource())))
                                .then(Commands.literal("unload").executes(c -> tidy(c.getSource(), "unload")))
                                .then(Commands.literal("prune").executes(c -> tidy(c.getSource(), "prune")))
                                .then(Commands.literal("drop").executes(c -> tidy(c.getSource(), "drop"))))
                        .then(Commands.literal("chart").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Optional<ShipEntity> s = Jumps.piloting(p);
                            if (s.isEmpty()) return fail(c.getSource(), p.getVehicle() instanceof ShipEntity
                                    ? "You are aboard, but not at the helm: only the ship's pilot opens the chart" : "Get into your ship first, then try again");
                            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new VoyagePayloads.Chart(Jumps.chart(p, s.get())));
                            return 1;
                        }))));
    }

    private static int hulk(CommandSourceStack s, boolean gloam) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        Random r = random(p.serverLevel());
        var design = gloam ? dev.primordia.core.voyage.ship.Yards.gloam(r) : dev.primordia.core.voyage.ship.Yards.corsair(r);
        Hulks.leave(p.serverLevel(), p.position().add(6, 4, 0), p.getYRot(), design, p);
        return ok(s, "Left a hulk beside you.");
    }

    static int ok(CommandSourceStack s, String msg) {
        s.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    static int fail(CommandSourceStack s, String msg) {
        s.sendFailure(Component.literal(msg));
        return 0;
    }

    /** Skips to a flying start: Civilization done, a Launch Pad beside you in your town, and a Dart with a full tank. */
    static int ready(ServerPlayer p) {
        CommandSourceStack src = p.createCommandSourceStack();
        if (Voyage.town(p).isEmpty()) dev.primordia.neoforge.stage.StageSkip.run(p, dev.primordia.core.stage.Stage.CIVILIZATION);
        var town = Voyage.town(p);
        if (town.isEmpty()) return fail(src, "Could not set up a town. Try /primordia skip civilization first.");
        ServerLevel level = p.serverLevel();
        // The star falls beside you, and you take its core: Civilization is done.
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(-6, 0, 0)).below();
        if (!dev.primordia.neoforge.stage.Stages.progress(p).completed().contains(dev.primordia.core.stage.Stage.CIVILIZATION)) {
            BlockPos core = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.get().id(), g);
            dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core);
            level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
        }
        var d = Voyage.Data.get(p.server);
        BlockPos pad = d.pad(town.get().id()).map(Voyage.Site::pos).orElse(null);
        var small = dev.primordia.core.voyage.ship.ShipClass.A;
        if (pad == null) {
            // Beside the player if a deck fits there; else one of the town's free plots is levelled for it.
            for (int dx = 2; dx <= 10 && pad == null; dx++)
                for (int dz = -4; dz <= 4 && pad == null; dz++) {
                    BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(dx, 0, dz));
                    Decks.Look look = Decks.look(level, at, town.get().id(), small);
                    if (look.blocked().isEmpty() && look.away().isEmpty() && level.getBlockState(at.below()).isSolid() && Voyage.forTestsPlacePad(p, level, at).isEmpty()) pad = at;
                }
            if (pad == null) pad = dev.primordia.neoforge.civ.CivTests.openPlot(p.server, town.get()).filter(at -> Voyage.forTestsPlacePad(p, level, at).isEmpty()).orElse(null);
            if (pad == null) return fail(src, "No spot on your town's land for the pad and its deck. Try more level land.");
        }
        if (Voyage.forTestsBody(p).isEmpty()) {
            if (!Decks.look(level, pad, town.get().id(), small).state().ready()) Decks.forTestsLay(level, pad, small);
            // Full pockets would leave no room for what the ship is made of: they are emptied while it is built.
            var pockets = p.getInventory().items;
            var kept = java.util.List.copyOf(pockets);
            pockets.clear();
            for (var e : dev.primordia.core.voyage.Hull.DART.cost.entrySet()) p.getInventory().add(stack(e.getKey(), e.getValue()));
            Voyage.forTestsUsePad(p, level, pad);
            for (int i = 0; i < 64 && DryDock.forTestsJob(p.server, p.getUUID()).isPresent(); i++) DryDock.forTestsStep(p.server, p.getUUID()); // the dry dock's work, at once
            var over = java.util.List.copyOf(pockets);
            for (int i = 0; i < pockets.size(); i++) pockets.set(i, kept.get(i));
            for (ItemStack s : over) if (!s.isEmpty()) p.getInventory().placeItemBackInInventory(s);
            if (d.ship(p.getUUID()).isEmpty()) return fail(src, "The ship could not be built at your Launch Pad (see the message above). Clear the ground round it and try again.");
        }
        d.ship(p.getUUID()).ifPresent(r -> d.putShip(r.withEnergy(r.stats().tank())));
        BlockPos at = pad;
        return ok(src, "Ready for space: your Launch Pad is at " + at.getX() + " " + at.getY() + " " + at.getZ()
                + " with a Dart on it and a full tank. Step in and hold jump to climb. " + (dev.primordia.neoforge.voyage.space.Deep.on()
                ? "Space starts at y " + dev.primordia.core.galaxy.DeepRules.LEAVE + "; the galaxy map key opens the map at any height."
                : "The galaxy map opens above y " + PlanetRules.CHART_ALTITUDE + "."));
    }

    /** Makes the test planet, if this world hasn't one, and goes there. From the console it only makes and opens it. */
    static int testPlanet(CommandSourceStack src) {
        var moon = dev.primordia.core.galaxy.TestPlanets.MOON;
        if (dev.primordia.neoforge.worldgen.RuntimePlanets.make(src.getServer(), moon) == null)
            return fail(src, "The test planet can't be made now. If you just dropped it, try again in a moment; else see the log.");
        return src.getPlayer() == null ? ok(src, "Opened " + moon.id().dimension()) : tp(src.getPlayer(), moon.id().dimension());
    }

    static int tidy(CommandSourceStack src, String what) {
        var id = dev.primordia.core.galaxy.TestPlanets.MOON.id();
        var server = src.getServer();
        var answer = switch (what) {
            case "prune" -> dev.primordia.neoforge.worldgen.RuntimePlanets.prune(server, id);
            case "drop" -> dev.primordia.neoforge.worldgen.RuntimePlanets.drop(server, id);
            default -> dev.primordia.neoforge.worldgen.RuntimePlanets.unload(server, id);
        };
        return switch (answer) {
            case STARTED -> ok(src, "The test planet: " + what + " under way. The log says when it is done.");
            case UNKNOWN -> fail(src, "There is no test planet. Make it with /primordia space planet test");
            case OCCUPIED -> fail(src, "Someone is on the test planet");
            case CLAIMED -> fail(src, "Someone has claimed land on the test planet");
            case BUSY -> fail(src, "The test planet is already being tidied");
        };
    }

    /** Goes to a planet (or home) now: as a jump if you pilot your ship, else on foot to the landing zone. */
    static int tp(ServerPlayer p, String target) {
        CommandSourceStack src = p.createCommandSourceStack();
        if (Jumps.piloting(p).isPresent()) {
            return Jumps.jump(p, target, true) ? ok(src, "Jumped to " + target) : fail(src, "Couldn't jump there (see the message above)");
        }
        String dim;
        if (PlanetRules.HOME.equals(target)) dim = Jumps.homeDim(p);
        else {
            Optional<Planet> planet = Planets.get(target);
            if (planet.isEmpty() || planet.get().dimension().isEmpty()) return fail(src, "No world for " + target);
            dim = planet.get().dimension();
        }
        ServerLevel to = Jumps.level(p.server, dim);
        if (to == null) return fail(src, "That world isn't loaded");
        to.getChunk(0, 0);
        BlockPos g = to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
        if (g.getY() <= to.getMinBuildHeight() + 1) g = new BlockPos(0, 80, 0);
        p.teleportTo(to, g.getX() + 0.5, g.getY() + 1, g.getZ() + 0.5, p.getYRot(), p.getXRot());
        return ok(src, "Went to " + target + " on foot (pilot your ship to bring it along)");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static ShipEntity forTestsShip(ServerLevel level, BlockPos at, dev.primordia.core.voyage.ship.ShipLayout d) {
        ShipEntity s = Voyage.SHIP.get().create(level);
        s.setUp(d, java.util.UUID.randomUUID(), 0);
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(s);
        return s;
    }

    public static int forTestsGloam(ServerPlayer p, int n) {
        return spawnCorsairs(p, n, true);
    }

    public static CorsairEntity forTestsCorsair(ServerLevel level, BlockPos at) {
        return forTestsShip(level, at, ShipKind.FIGHTER);
    }

    /** Empties a ship's shield pool. */
    public static void forTestsEmptyShield(ShipEntity s) {
        s.setShieldPool(0);
    }

    /** Every pip its engines have is out, as if hits had worn them, whatever its shield holds. */
    public static void forTestsWearEngines(CorsairEntity c) {
        while (c.knock(dev.primordia.core.voyage.ship.PowerSystem.ENGINES)) { }
    }

    /** How worn its next engine pip is. */
    public static float forTestsStrain(CorsairEntity c) {
        return c.strain();
    }

    /** Whether it is stopped but its party covers it. */
    public static boolean forTestsAdrift(CorsairEntity c, ServerPlayer by) {
        return c.checkAdrift(by);
    }

    public static boolean forTestsCovered(CorsairEntity c) {
        return c.covered();
    }

    /** Puts a ship in a colony raid, which can't be disabled: it gives up instead of going adrift. */
    public static void forTestsRaiding(CorsairEntity c) {
        c.raiding = true;
    }

    /** One second of its life: adrift checks, then its mind. */
    public static void forTestsSecond(CorsairEntity c) {
        c.tickCount += 20;
        c.onSecond((ServerLevel) c.level());
    }

    /** One second of a ship's mind, as its tick would run it. */
    public static void forTestsThink(CorsairEntity c, int seconds) {
        for (int i = 0; i < seconds && !c.isRemoved(); i++) {
            c.tickCount += 20;
            c.think((ServerLevel) c.level());
        }
    }

    /** What a ship is after now. */
    @Nullable public static LivingEntity forTestsTarget(CorsairEntity c) {
        return c.target();
    }

    public static void forTestsCripple(ShipEntity s) {
        s.cripple(1);
    }

    /** One of an empire's ships, for tests. */
    public static CorsairEntity forTestsEmpireShip(ServerLevel level, BlockPos at, String empireId, ShipKind kind) {
        CorsairEntity c = EMPIRE_SHIP.get().create(level);
        c.flyFor(empireId, Empires.get(empireId).orElseThrow(), kind, kind == ShipKind.MERCHANT ? CorsairEntity.Duty.TRADE : CorsairEntity.Duty.GUARD, random(level));
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(c);
        return c;
    }

    public static CorsairEntity forTestsShip(ServerLevel level, BlockPos at, ShipKind kind) {
        CorsairEntity c = CORSAIR.get().create(level);
        c.fly(false, kind, random(level));
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(c);
        return c;
    }

    /** A Corsair's design, for tests. */
    public static dev.primordia.core.voyage.ship.ShipLayout forTestsCorsairDesign(ServerLevel level) {
        return dev.primordia.core.voyage.ship.Yards.corsair(random(level));
    }

    /** A Gloam ship, for tests. */
    public static CorsairEntity forTestsGloam(ServerLevel level, BlockPos at) {
        CorsairEntity c = CORSAIR.get().create(level);
        c.fly(true, ShipKind.FIGHTER, random(level));
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(c);
        return c;
    }

    public static BlockPos forTestsDerelict(ServerLevel level, BlockPos near) {
        return derelict(level, near, 1, new Random(3));
    }

}
