package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Sickness;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Sickness on a planet with life, in the world ({@link Sickness}), as Spore's eco-disaster mission. Each dawn a town
 * with someone online may find one planet in its reach fallen sick, colony worlds too. While someone is on that planet,
 * its sick creatures come out in herds, coughing green. Destroy {@link Sickness#KILLS} of them with the ship's weapons,
 * or take them up in the Lift beam, where they die. Killing too many healthy creatures there fails it, and so does
 * running out of days: the species is then gone from that planet. Saved in the world data {@code primordia_sickness}.
 */
public final class Sicknesses {
    private Sicknesses() {}

    /** The persistent tag a sick creature carries: the planet it is sick on. */
    static final String TAG = "PrimordiaSick";
    /** Seconds between bringing another herd out near a player on a planet that has too few loaded. */
    private static final int MUSTER_EVERY = 30;

    private static final ServerScoped<long[]> lastDay = ServerScoped.of(() -> new long[]{Long.MIN_VALUE}); // memory-only: the dawn runs once a day, and again after a restart only if nothing is saved for it
    private static final ServerScoped<Map<String, Long>> mustered = ServerScoped.of(HashMap::new); // memory-only: when each planet last had a herd brought out
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(java.util.HashSet::new); // memory-only: the sick creatures brought out this session; any other comes back from disk and goes
    /** How far from every player a sick creature may be before it goes: more come out where someone is. */
    private static final double STRAY = 96;

    static void register() {
        WorldClock.every(20, Sicknesses::second);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof CreatureEntity c)) return;
            // A sick creature saved with its chunk is gone when the chunk loads again: more come out while someone is there.
            // One that is well, or somewhere else, is an ordinary creature.
            if (c.getPersistentData().contains(TAG) && !ours.get().contains(c.getUUID())) {
                String planet = c.getPersistentData().getString(TAG);
                if (Data.get(level.getServer()).cases.containsKey(planet) && Planets.entryAt(level).map(Map.Entry::getKey).orElse("").equals(planet)) e.setCanceled(true);
                else heal(c);
                return;
            }
            // A species lost to sickness is gone from that planet: none of it comes into the wild there again.
            if (wild(c) && c.genome().isPresent() && gone(level.getServer(), level.dimension().location().toString(), c.genome().get().id().toString())) e.setCanceled(true);
        });
        // Nothing to farm: a sick creature drops nothing and gives no experience (nor DNA: Progression).
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDropsEvent e) -> { if (isSick(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent e) -> { if (isSick(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> died(e.getEntity(), e.getSource()));
    }

    /** A wild creature: no owner, no tribe. */
    private static boolean wild(CreatureEntity c) {
        return !c.isTame() && c.groupOwner().isEmpty();
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------

    static void second(MinecraftServer server) {
        long day = WorldClock.day(server);
        long[] last = lastDay.get();
        if (last[0] != day) {
            last[0] = day;
            if (!dev.primordia.neoforge.util.SharedTestWorld.is(server)) dawn(server, day); // tests run their own dawns: a sickness would land on other tests' planets
        }
        Data d = Data.get(server);
        if (d.cases.isEmpty()) return;
        // A day counts only if someone of the town was online for it; on a colony world, someone of every town with a colony there.
        for (Sickness.Case c : List.copyOf(d.cases.values())) {
            if (c.seen()) continue;
            Set<String> by = d.seenBy.computeIfAbsent(c.planet(), k -> new LinkedHashSet<>());
            Set<String> need = towns(server, c);
            for (String t : need) if (!by.contains(t) && online(server, t)) { by.add(t); d.setDirty(); }
            if (by.containsAll(need)) {
                d.cases.put(c.planet(), c.seenToday());
                d.setDirty();
            }
        }
        long now = server.overworld().getGameTime();
        for (ServerLevel level : server.getAllLevels()) {
            var here = Planets.entryAt(level);
            if (here.isEmpty() || level.players().isEmpty()) continue;
            Sickness.Case c = d.cases.get(here.get().getKey());
            if (c == null) continue;
            List<CreatureEntity> sick = sick(level, c.planet());
            // One far from everyone goes: it isn't saved, and more come out where someone is.
            sick.removeIf(s -> {
                if (level.getNearestPlayer(s, STRAY) != null) return false;
                ours.get().remove(s.getUUID());
                s.discard();
                return true;
            });
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) continue;
                Long was = mustered.get().get(c.planet());
                int more = Sickness.herd(now ^ c.planet().hashCode(), c.toMuster(sick.size()));
                if (more <= 0 || was != null && now - was < MUSTER_EVERY * 20L) break;
                mustered.get().put(c.planet(), now);
                List<CreatureEntity> out = muster(level, p, here.get().getValue(), c, more);
                c = c.mustering(out.size());
                d.cases.put(c.planet(), c);
                d.setDirty();
                sick.addAll(out);
            }
            for (CreatureEntity s : sick) { // they cough
                level.sendParticles(ParticleTypes.ITEM_SLIME, s.getX(), s.getY() + s.getBbHeight() * 0.8, s.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
                if (!s.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) s.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 0, true, false));
            }
        }
    }

    /**
     * The towns a sickness is for: on a colony world, every town with a colony there (any may cure it, all are told, and
     * a day counts only once each has been online); elsewhere, the town it was rolled for.
     */
    static Set<String> towns(MinecraftServer server, Sickness.Case c) {
        Set<String> out = colonyTowns(server, c.planet());
        if (out.isEmpty()) out.add(c.town());
        return out;
    }

    /** The sick planet a player's town may cure, soonest lost first, for the Voyage guide. */
    static Optional<dev.primordia.core.voyage.VoyageGuide.Sick> forTown(ServerPlayer p) {
        Optional<String> town = Voyage.town(p).map(t -> t.id().toString());
        if (town.isEmpty()) return Optional.empty();
        return Data.get(p.server).cases.values().stream()
                .filter(c -> towns(p.server, c).contains(town.get()))
                .min(java.util.Comparator.comparingInt(Sickness.Case::daysLeft))
                .map(c -> new dev.primordia.core.voyage.VoyageGuide.Sick(Planets.get(c.planet()).map(Planet::name).orElse(c.planet()),
                        c.destroyed(), Sickness.KILLS, c.daysLeft()));
    }

    private static Set<String> colonyTowns(MinecraftServer server, String planet) {
        Set<String> out = new java.util.TreeSet<>();
        for (var o : Climates.colonies(server, planet)) out.add(o.town().toString());
        return out;
    }

    static List<UUID> members(MinecraftServer server, Set<String> towns) {
        List<UUID> out = new ArrayList<>();
        for (String t : towns) TownSavedData.get(server).get(UUID.fromString(t)).ifPresent(town -> out.addAll(RivalCities.members(server, town)));
        return out;
    }

    private static boolean online(MinecraftServer server, String town) {
        return TownSavedData.get(server).get(UUID.fromString(town))
                .map(t -> RivalCities.members(server, t).stream().anyMatch(u -> server.getPlayerList().getPlayer(u) != null)).orElse(false);
    }

    /** What happens at dawn: each sickness loses a day if its town was online, and a town may find a planet in its reach sick. */
    static void dawn(MinecraftServer server, long day) {
        age(server);
        Data d = Data.get(server);
        long seed = server.overworld().getSeed();
        for (Town t : TownSavedData.get(server).all()) {
            if (!online(server, t.id().toString()) || !abroad(server, t)) continue; // never while nobody can see it, nor before they are at home in space
            if (Threats.calm(day, ColonyThreats.lastThreat(server, t.id()))) continue; // a calm day after a raid
            Set<String> reach = reach(server, t.id());
            long lastStart = d.lastStart.getOrDefault(t.id(), Long.MIN_VALUE / 2);
            if (!Sickness.mayStart(d.cases.values(), reach, lastStart, day) || !Sickness.today(seed, t.id().toString(), day, Deeds.townHolds(server, t.id(), dev.primordia.core.voyage.StagePower.GREEN_KEEPER) ? dev.primordia.core.voyage.StagePower.RARER : 1)) continue;
            List<String> may = reach.stream().filter(id -> mayFallSick(server, id, t.id())).sorted().toList();
            Optional<String> planet = Sickness.pick(seed, t.id().toString(), day, may);
            if (planet.isEmpty() || Sickness.keepsWell(seed, planet.get(), day, rows(server, planet.get()))) continue;
            start(server, planet.get(), t.id(), day);
        }
    }

    /** The day a sickness last began for a town, or a very small number if never. */
    static long lastStart(MinecraftServer server, UUID town) {
        return Data.get(server).lastStart.getOrDefault(town, Long.MIN_VALUE / 2);
    }

    /**
     * Whether a town is far enough into space to be asked for help, as Spore shields a new player: it has a colony, or
     * one of its pilots has landed on {@link Sickness#LANDINGS} planets.
     */
    static boolean abroad(MinecraftServer server, Town t) {
        return !Voyage.Data.get(server).outposts(t.id()).isEmpty()
                || RivalCities.members(server, t).stream().anyMatch(m -> Deeds.count(server, m, dev.primordia.api.event.DeedEvent.PLANET_LANDED) >= Sickness.LANDINGS);
    }

    /**
     * Whether a sickness rolled for a town may strike a planet. Colony worlds fall sick too, their life is as real as any
     * other's, but only for a town with a colony there: no town's colony is put at stake by another's roll. A sanctuary
     * never does, nor a planet whose every row of plants and animals is full.
     */
    static boolean mayFallSick(MinecraftServer server, String planetId, UUID town) {
        if (Data.get(server).cases.containsKey(planetId) || Sanctuaries.is(server, planetId) || rows(server, planetId) >= dev.primordia.core.voyage.FoodWeb.ROWS) return false;
        Set<String> there = colonyTowns(server, planetId);
        return there.isEmpty() || there.contains(town.toString());
    }

    /** The full rows of a planet's {@link dev.primordia.core.voyage.FoodWeb}: the richer its life, the better it keeps itself. */
    private static int rows(MinecraftServer server, String planetId) {
        var w = Voyage.Data.get(server).climates.get(planetId);
        return w == null ? 0 : w.rows();
    }

    /** One dawn for every sickness: a day gone where its town was online, and those out of days fail. */
    static void age(MinecraftServer server) {
        Data d = Data.get(server);
        d.seenBy.clear();
        for (Sickness.Case c : List.copyOf(d.cases.values())) {
            Sickness.Case next = c.dawn();
            d.cases.put(c.planet(), next);
            d.setDirty();
            next.failed().ifPresent(why -> fail(server, next, why));
        }
    }

    /** A planet falls sick: one of its species, picked from the town and the day. False if it has no species. */
    static boolean start(MinecraftServer server, String planetId, UUID town, long day) {
        Planet planet = Planets.get(planetId).orElse(null);
        if (planet == null) return false;
        List<Genome> species = PlanetLife.species(server.overworld(), planet);
        Optional<Genome> g = Sickness.pick(server.overworld().getSeed() ^ 0x51C4L, town.toString(), day, species);
        if (g.isEmpty()) return false;
        Data d = Data.get(server);
        Sickness.Case c = Sickness.Case.begin(planetId, g.get().id().toString(), town.toString(), day);
        d.cases.put(planetId, c);
        d.lastStart.put(town, day);
        d.setDirty();
        // Brief H turns these lines into an incoming call from whoever holds the star, as in Spore.
        List<UUID> told = members(server, towns(server, c));
        Notify.newsAll(server, told, Notify.Tone.NOTE, "voyage.sick.began", g.get().name(), planet.name(), Sickness.KILLS, Sickness.LASTS, Sickness.HEALTHY);
        holder(server, planetId, town).flatMap(Empires::get).ifPresent(e -> Notify.newsAll(server, told, Notify.Tone.NOTE, "voyage.sick.plea", e.name(), planet.name()));
        return true;
    }

    /**
     * A sickness fails, out of days or for too many healthy creatures killed: the species is gone from that planet,
     * whoever holds the star thinks less of the town, any Cure job for it fails, and on the town's own colony world the
     * planet drops a level.
     */
    static void fail(MinecraftServer server, Sickness.Case c, Sickness.Failure why) {
        Data d = Data.get(server);
        Set<String> towns = towns(server, c);
        d.cases.remove(c.planet());
        d.seenBy.remove(c.planet());
        Planet planet = Planets.get(c.planet()).orElse(null);
        String name = planet == null ? c.planet() : planet.name(), kind = speciesName(server, planet, c.species()); // before it is gone
        vanish(server, c.planet(), c.species());
        UUID town = UUID.fromString(c.town());
        Optional<String> holder = holder(server, c.planet(), town);
        // The empire remembers a species ended on its world (Spore's extinction event).
        int felt = holder.map(h -> Standing.feel(server, town, h, dev.primordia.core.voyage.EmpireDeeds.SPECIES_ENDED, 1, null).delta()).orElse(0);
        List<UUID> told = members(server, towns);
        Notify.newsAll(server, told, Notify.Tone.DANGER,
                (why == Sickness.Failure.HARM ? "voyage.sick.failed_harm" : "voyage.sick.failed_time") + (holder.flatMap(Empires::get).isPresent() ? "" : "_alone"), kind, name,
                holder.flatMap(Empires::get).map(Empire::name).orElse(""), Math.abs(felt));
        for (String t : towns) Jobs.cureFailed(server, UUID.fromString(t), c.planet());
        lost(server, c.planet(), told, name);
    }

    /**
     * A town ends a species on a planet with a Species ender: gone as one lost to sickness is, with the same level lost
     * on a colony world. Whoever holds the star remembers it. A sickness of that species there is over, and lost.
     */
    static void end(MinecraftServer server, String planetId, String species, @Nullable UUID town, ServerPlayer by) {
        Data d = Data.get(server);
        Sickness.Case sick = d.cases.get(planetId);
        if (sick != null && sick.species().equals(species)) fail(server, sick, Sickness.Failure.HARM);
        else {
            vanish(server, planetId, species);
            if (town != null) holder(server, planetId, town).ifPresent(h -> Standing.feel(server, town, h, dev.primordia.core.voyage.EmpireDeeds.SPECIES_ENDED, 1, by));
            lost(server, planetId, List.of(by.getUUID()), Planets.get(planetId).map(Planet::name).orElse(planetId));
        }
    }

    /** A colony world that loses a species drops a level: whoever's colonies they are, they are told. */
    private static void lost(MinecraftServer server, String planetId, List<UUID> told, String name) {
        if (colonyTowns(server, planetId).isEmpty()) return;
        Climates.dropLevel(server, planetId);
        Notify.newsAll(server, told, Notify.Tone.DANGER, "voyage.sick.colony_fell", name);
    }

    /** A species is gone from a planet from now on, and every one of it there with it. */
    private static void vanish(MinecraftServer server, String planetId, String species) {
        Data d = Data.get(server);
        d.gone.computeIfAbsent(Planets.get(planetId).map(Planet::dimension).orElse(planetId), k -> new LinkedHashSet<>()).add(species);
        d.setDirty();
        for (ServerLevel level : server.getAllLevels())
            if (Planets.entryAt(level).map(Map.Entry::getKey).orElse("").equals(planetId))
                for (Entity e : com.google.common.collect.Lists.newArrayList(level.getAllEntities())) // a copy: discarding while walking the level's own skips some
                    if (e instanceof CreatureEntity s && s.isAlive() && (planetId.equals(s.getPersistentData().getString(TAG)) || wild(s))
                            && s.genome().map(g -> g.id().toString().equals(species)).orElse(false)) {
                        level.sendParticles(ParticleTypes.POOF, s.getX(), s.getY() + 0.5, s.getZ(), 10, 0.3, 0.3, 0.3, 0.02);
                        ours.get().remove(s.getUUID());
                        s.discard();
                    }
    }

    private static String speciesName(MinecraftServer server, @Nullable Planet planet, String species) {
        if (planet == null) return species;
        return PlanetLife.species(server.overworld(), planet).stream().filter(g -> g.id().toString().equals(species)).findFirst().map(Genome::name).orElse(species);
    }

    // ---- where -------------------------------------------------------------------------------------------------

    /** The planets with life in a town's reach: those circling the stars it has charted, and the home star's. */
    static Set<String> reach(MinecraftServer server, UUID town) {
        Set<Integer> charted = new LinkedHashSet<>(Galaxies.Data.get(server).charted(town));
        charted.add(Galaxies.galaxy(server).home().address());
        Set<String> out = new LinkedHashSet<>();
        for (String id : living(server)) star(server, id).filter(s -> charted.contains(s.address())).ifPresent(s -> out.add(id));
        return out;
    }

    /** Every planet that has life and can be reached: the written ones and those made since. */
    static List<String> living(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        Planets.all().forEach((id, p) -> { if (p.reachable() && !p.life().isNone()) out.add(id); });
        for (var r : RuntimePlanets.all(server)) {
            Planet p = r.planet();
            if (!p.life().isNone() && !WorldBreaker.broken(server, r.id().dimension()) && !out.contains(r.id().dimension())) out.add(r.id().dimension());
        }
        return out;
    }

    /** The planet is gone, and its sickness with it. */
    static void forget(MinecraftServer server, String planet) {
        if (Data.get(server).cases.remove(planet) != null) Data.get(server).setDirty();
    }

    /** The star a planet circles. */
    static Optional<Star> star(MinecraftServer server, String planetId) {
        Optional<Star> made = Landings.star(server, planetId);
        if (made.isPresent()) return made;
        // A written planet circles the star of its part in the story; a made one with no address circles none.
        return Optional.ofNullable(Planets.all().get(planetId)).map(p -> Galaxies.galaxy(server).role(p.starRole()));
    }

    /** The empire that holds a planet's star as this town finds it, if one does. */
    static Optional<String> holder(MinecraftServer server, String planetId, @Nullable UUID town) {
        return star(server, planetId).flatMap(s -> EmpireRealms.empireAt(server, s.address(), town));
    }

    /** The sick planets by the star they circle, for the galaxy map: the planet's name. */
    static Map<Integer, String> byStar(MinecraftServer server) {
        Map<Integer, String> out = new HashMap<>();
        for (Sickness.Case c : Data.get(server).cases.values())
            star(server, c.planet()).ifPresent(s -> out.put(s.address(), Planets.get(c.planet()).map(Planet::name).orElse(c.planet())));
        return out;
    }

    public static Optional<Sickness.Case> at(MinecraftServer server, String planetId) {
        return Optional.ofNullable(Data.get(server).cases.get(planetId));
    }

    /** A creature is set down from a ship: if its species was lost to sickness on this planet, it lives there again. */
    static void restock(ServerLevel level, String species) {
        Data d = Data.get(level.getServer());
        Set<String> lost = d.gone.get(level.dimension().location().toString());
        if (lost != null && lost.remove(species)) d.setDirty();
    }

    /** Whether a species was lost to sickness on the planet of this dimension. */
    public static boolean gone(MinecraftServer server, String dimension, String species) {
        Set<String> lost = Data.get(server).gone.get(dimension);
        return lost != null && lost.contains(species);
    }

    // ---- the sick creatures ------------------------------------------------------------------------------------

    /** The planet a creature is sick on, if it is sick. */
    static Optional<String> sickOn(CreatureEntity c) {
        return c.getPersistentData().contains(TAG) ? Optional.of(c.getPersistentData().getString(TAG)) : Optional.empty();
    }

    public static boolean isSick(Entity e) {
        return e instanceof CreatureEntity c && sickOn(c).isPresent();
    }

    /** The sick creatures out on a planet: only those brought out this session can be, as any other is gone when it loads. */
    static List<CreatureEntity> sick(ServerLevel level, String planetId) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID u : List.copyOf(ours.get()))
            if (level.getEntity(u) instanceof CreatureEntity c && c.isAlive() && planetId.equals(c.getPersistentData().getString(TAG))) out.add(c);
        return out;
    }

    /** Brings a herd of sick creatures of the species out in the open, a short walk from a player. */
    private static List<CreatureEntity> muster(ServerLevel level, ServerPlayer near, Planet planet, Sickness.Case c, int n) {
        List<CreatureEntity> out = new ArrayList<>();
        Genome body = PlanetLife.species(level, planet).stream().filter(g -> g.id().toString().equals(c.species())).findFirst().orElse(null);
        if (body == null) return out;
        // One spot a short walk off, on ground that is running; none this time if there is none, and more come later.
        double turn = level.random.nextDouble() * Math.PI * 2;
        int cx = 0, cz = 0;
        boolean found = false;
        for (int tries = 0; tries < 8 && !found; tries++) {
            double a = turn + tries * Math.PI / 4, way = 24 + level.random.nextDouble() * 10;
            cx = (int) Math.round(near.getX() + Math.cos(a) * way);
            cz = (int) Math.round(near.getZ() + Math.sin(a) * way);
            found = level.isPositionEntityTicking(new BlockPos(cx, near.getBlockY(), cz));
        }
        if (!found) return out;
        for (int i = 0; i < n; i++) { // the herd stands together
            int x = cx + level.random.nextInt(5) - 2, z = cz + level.random.nextInt(5) - 2;
            if (!level.isPositionEntityTicking(new BlockPos(x, near.getBlockY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y <= level.getMinBuildHeight() + 1) continue;
            CreatureEntity s = Primordia.CREATURE.get().create(level);
            if (s == null) continue;
            s.setGenome(body);
            s.moveTo(x + 0.5, y, z + 0.5, level.random.nextFloat() * 360, 0);
            s.getPersistentData().putString(TAG, c.planet());
            ours.get().add(s.getUUID());
            s.setCustomName(Notify.text("voyage.sick.name", body.name()).withStyle(ChatFormatting.DARK_GREEN));
            if (level.addFreshEntity(s)) out.add(s);
        }
        return out;
    }

    private static void heal(CreatureEntity c) {
        c.getPersistentData().remove(TAG);
        c.setCustomName(null);
        c.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
    }

    /** Who a kill counts for: a player, or the pilot of the ship that fired. */
    @Nullable
    private static ServerPlayer killer(DamageSource source) {
        Entity by = source.getEntity();
        if (by instanceof ShipEntity ship) by = ship.getControllingPassenger();
        return by instanceof ServerPlayer p ? p : null;
    }

    /**
     * A creature died on a sick planet. A sick one killed by a player counts toward the cure; a healthy wild one killed
     * by someone of the town the sickness is for counts toward the harm that fails it.
     */
    static void died(Entity victim, DamageSource source) {
        if (!(victim instanceof CreatureEntity c) || !(c.level() instanceof ServerLevel level)) return;
        ServerPlayer p = killer(source);
        if (p == null) return;
        String here = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
        Data d = Data.get(level.getServer());
        Sickness.Case k = d.cases.get(here);
        if (k == null) return;
        if (sickOn(c).filter(here::equals).isPresent()) {
            ours.get().remove(c.getUUID());
            destroyed(p, k);
            return;
        }
        Set<String> towns = towns(level.getServer(), k);
        if (!wild(c) || Voyage.town(p).map(t -> !towns.contains(t.id().toString())).orElse(true)) return;
        k = k.harmed();
        d.cases.put(here, k);
        d.setDirty();
        if (k.failed().isPresent()) fail(level.getServer(), k, k.failed().get());
        else Notify.bar(p, Notify.Tone.DANGER, "voyage.sick.harmed", k.healthy(), Sickness.HEALTHY);
    }

    /**
     * The Lift beam is taking a creature aboard. A sick one counts as destroyed and dies in the beam: true then, and it
     * is not taken.
     */
    static boolean lifting(ServerPlayer p, Entity e) {
        if (!(e instanceof CreatureEntity c) || !(c.level() instanceof ServerLevel level)) return false;
        String here = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
        if (sickOn(c).filter(here::equals).isEmpty()) return false;
        Sickness.Case k = Data.get(p.server).cases.get(here);
        level.sendParticles(ParticleTypes.ITEM_SLIME, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(), 16, 0.4, 0.4, 0.4, 0.05);
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(), 10, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, c.blockPosition(), SoundEvents.GENERIC_DEATH, SoundSource.NEUTRAL, 0.8f, 1.2f);
        ours.get().remove(c.getUUID());
        c.discard();
        if (k != null) destroyed(p, k);
        return true;
    }

    /** A sick creature was destroyed by a player. */
    private static void destroyed(ServerPlayer p, Sickness.Case c) {
        Data d = Data.get(p.server);
        c = c.destroy();
        d.cases.put(c.planet(), c);
        d.setDirty();
        if (!c.cured()) Notify.bar(p, Notify.Tone.NEWS, "voyage.sick.destroyed", c.destroyed(), Sickness.KILLS);
        else cured(p, c);
    }

    /** The last sick creature is destroyed: DNA and money to who did it, standing with whoever holds the star, and any Cure job done. */
    private static void cured(ServerPlayer p, Sickness.Case c) {
        MinecraftServer server = p.server;
        Data d = Data.get(server);
        d.cases.remove(c.planet());
        d.setDirty();
        String name = Planets.get(c.planet()).map(Planet::name).orElse(c.planet());
        Progression.giveDna(p, Sickness.DNA, "curing " + name);
        Money.earn(p, Sickness.PAY, MoneyRules.JOB);
        Town town = Voyage.town(p).orElse(null);
        Optional<String> holder = holder(server, c.planet(), town == null ? null : town.id());
        // The empire hears of it as a job done for it, the size of a Cure job's standing.
        int felt = town != null && holder.isPresent() ? Standing.feel(server, town.id(), holder.get(), dev.primordia.core.voyage.EmpireDeeds.JOB_DONE, Sickness.STANDING, p).delta() : 0;
        Notify.news(p, Notify.Tone.NEWS, holder.flatMap(Empires::get).isPresent() ? "voyage.sick.cured_empire" : "voyage.sick.cured", name, Sickness.DNA, Money.text(Sickness.PAY),
                holder.flatMap(Empires::get).map(Empire::name).orElse(""), felt);
        Set<String> towns = towns(server, c);
        if (town != null) towns.add(town.id().toString());
        for (String t : towns) Jobs.cured(server, UUID.fromString(t), c.planet());
    }

    // ---- saving ------------------------------------------------------------------------------------------------

    /** World data {@code primordia_sickness}: the sick planets, and when each town's reach last fell sick. */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_sickness";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<String, Sickness.Case> cases = new LinkedHashMap<>();
        final Map<UUID, Long> lastStart = new LinkedHashMap<>();
        /** The species lost to sickness, by the dimension of the planet they are gone from. */
        final Map<String, Set<String>> gone = new LinkedHashMap<>();
        /** The towns seen online today, by sick planet: a day counts once all those it is for were. */
        final Map<String, Set<String>> seenBy = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Sickness.Case c : cases.values()) {
                CompoundTag e = new CompoundTag();
                e.putString("Planet", c.planet());
                e.putString("Species", c.species());
                e.putString("Town", c.town());
                e.putLong("Start", c.start());
                e.putInt("Destroyed", c.destroyed());
                e.putInt("Mustered", c.mustered());
                e.putInt("Healthy", c.healthy());
                e.putInt("DaysLeft", c.daysLeft());
                e.putBoolean("Seen", c.seen());
                ListTag by = new ListTag();
                seenBy.getOrDefault(c.planet(), Set.of()).forEach(t -> by.add(net.minecraft.nbt.StringTag.valueOf(t)));
                e.put("SeenBy", by);
                l.add(e);
            }
            tag.put("Cases", l);
            CompoundTag last = new CompoundTag();
            lastStart.forEach((town, day) -> last.putLong(town.toString(), day));
            tag.put("LastStart", last);
            CompoundTag lost = new CompoundTag();
            gone.forEach((dim, species) -> {
                ListTag ids = new ListTag();
                species.forEach(id -> ids.add(net.minecraft.nbt.StringTag.valueOf(id)));
                lost.put(dim, ids);
            });
            tag.put("Gone", lost);
            return Versioned.stamp(tag, SaveFormats.SICKNESS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.SICKNESS);
            Data d = new Data();
            for (Tag t : tag.getList("Cases", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.cases.put(e.getString("Planet"), new Sickness.Case(e.getString("Planet"), e.getString("Species"), e.getString("Town"), e.getLong("Start"),
                        e.getInt("Destroyed"), e.getInt("Mustered"), e.getInt("Healthy"), e.getInt("DaysLeft"), e.getBoolean("Seen")));
                Set<String> by = new LinkedHashSet<>();
                for (Tag s : e.getList("SeenBy", Tag.TAG_STRING)) by.add(s.getAsString());
                if (!by.isEmpty()) d.seenBy.put(e.getString("Planet"), by);
            }
            CompoundTag last = tag.getCompound("LastStart");
            for (String k : last.getAllKeys()) d.lastStart.put(UUID.fromString(k), last.getLong(k));
            CompoundTag lost = tag.getCompound("Gone");
            for (String dim : lost.getAllKeys()) {
                Set<String> ids = new LinkedHashSet<>();
                for (Tag t : lost.getList(dim, Tag.TAG_STRING)) ids.add(t.getAsString());
                d.gone.put(dim, ids);
            }
            return d;
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static boolean forTestsStart(MinecraftServer server, String planetId, UUID town, long day) {
        return start(server, planetId, town, day);
    }

    public static boolean forTestsMayFallSick(MinecraftServer server, String planetId, UUID town) {
        return mayFallSick(server, planetId, town);
    }

    /** One dawn for the sicknesses there are. No new one starts, so other tests' planets stay well. */
    public static void forTestsDawn(MinecraftServer server) {
        age(server);
    }

    /** Marks every sickness as seen today, as if its town had been online. */
    public static void forTestsSeen(MinecraftServer server) {
        Data d = Data.get(server);
        d.cases.replaceAll((k, c) -> c.seenToday());
        d.setDirty();
    }

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    /** A second with no wait since the last herd: another comes out at once if more may. */
    public static void forTestsMuster(MinecraftServer server) {
        mustered.get().clear();
        second(server);
    }

    public static List<CreatureEntity> forTestsSick(ServerLevel level, String planetId) {
        return sick(level, planetId);
    }

    public static void forTestsForget(MinecraftServer server, @Nullable UUID town) {
        Data d = Data.get(server);
        d.cases.clear();
        d.gone.clear();
        d.seenBy.clear();
        if (town != null) d.lastStart.remove(town);
        d.setDirty();
        mustered.get().clear();
        ours.get().clear();
    }

    public static Data forTestsReload(MinecraftServer server) {
        return Data.load(Data.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
    }

    public static Map<String, Sickness.Case> forTestsCases(Data d) {
        return Map.copyOf(d.cases);
    }
}
