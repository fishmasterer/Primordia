package dev.primordia.neoforge.voyage;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraLook;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Vents;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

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
 * Every planet's climate, life and level, in the world ({@link Climate}, {@link FoodWeb}, {@link TerraRules}). There is
 * one record for a planet, shared by all teams, kept in the voyage data. The devices in it work each dawn whether or
 * not the planet is loaded; what lives in a colony's land is counted while someone is there and remembered after.
 */
public final class Climates {
    private Climates() {}

    /** One device: where it stands, what it is and whose it is. */
    record Stand(long pos, Climate.Device kind, UUID town) {}

    /** The last day a team's ship pushed a gauge. */
    record Pushed(UUID team, String gauge, long day) {}

    /** One planet's record. */
    static final class World {
        final String planet;
        /** Null until the planet is first looked at after an old save was moved across: it needs the planet's file. */
        Climate climate;
        TerraRules.Stage stage = TerraRules.Stage.BARREN;
        long day = -1;
        /** Rows an operator filled by command. */
        int granted;
        final List<Stand> devices = new ArrayList<>();
        /** What was last counted in each colony's land, by its town and key. */
        final Map<String, FoodWeb.Census> lands = new LinkedHashMap<>();
        /**
         * Whether this record's levels are measured as one distance, as in Spore. New records are; one read from an
         * older save is moved across once by {@link #world} and then marked.
         */
        boolean round = true;
        /** Whether its water has been measured: a record from before the third gauge gets its water once, from {@link #world}. */
        boolean wet = true;
        /** What fighting and tools have done to it and dawn has yet to bring. */
        dev.primordia.core.voyage.Marks marks = new dev.primordia.core.voyage.Marks();
        /** The water everything that follows it was last told of, or -1. */
        int told = -1; // memory-only: told again
        /** Each team's push of each gauge today; older ones go when the next is made. */
        final List<Pushed> pushes = new ArrayList<>();
        /** The sky and water its team chose ({@link Tinting}). */
        dev.primordia.core.voyage.PlanetTint tint = dev.primordia.core.voyage.PlanetTint.NONE;
        /** The day they last chose, or -1. */
        long tintDay = -1;

        World(String planet) {
            this.planet = planet;
        }

        List<Climate.Device> kinds() {
            return devices.stream().map(Stand::kind).toList();
        }

        /** The day a team last pushed a gauge here, or -1. */
        long lastPush(UUID team, String gauge) {
            return pushes.stream().filter(x -> x.team().equals(team) && x.gauge().equals(gauge)).mapToLong(Pushed::day).max().orElse(-1);
        }

        int rows() {
            return Math.max(granted, FoodWeb.filled(FoodWeb.rows(lands.values())));
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(Climates::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Load e) -> {
            if (!(e.getLevel() instanceof ServerLevel level)) return;
            Planets.entryAt(level).ifPresent(p -> dev.primordia.neoforge.worldgen.Seas.open(level, p.getKey(), p.getValue(),
                    Voyage.Data.get(level.getServer()).climates.containsKey(p.getKey()) ? seaShift(world(level.getServer(), p.getKey())) : 0));
        });
        // A creature set down from a ship counts at once, once it stands in the world.
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.SpecimenEvent.Released e) -> {
            if (!(e.getCreature().level() instanceof ServerLevel level) || e.getPlanet().isEmpty()) return;
            double x = e.getCreature().getX(), z = e.getCreature().getZ();
            WorldClock.later(level.getServer(), 1, () -> countNear(level, e.getPlanet().get(), x, z));
        });
        // One lifted at the home star is missed at once, so the next is judged by what is left ({@link #holdsLevel}).
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.SpecimenEvent.Lifted e) -> {
            if (!(e.getCreature().level() instanceof ServerLevel level) || e.getPlanet().filter(Climates::homeStar).isEmpty()) return;
            double x = e.getCreature().getX(), z = e.getCreature().getZ();
            WorldClock.later(level.getServer(), 1, () -> countNear(level, e.getPlanet().get(), x, z));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (!(e.getState().getBlock() instanceof Terraform.DeviceBlock) || !(e.getPlayer() instanceof ServerPlayer p) || !keepsDevice(p, e.getPos())) return;
            e.setCanceled(true);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.terra.theirs");
        });
    }

    /** Counts again what lives in every colony's land that a spot is in. */
    private static void countNear(ServerLevel level, String planet, double x, double z) {
        for (Outpost o : colonies(level.getServer(), planet))
            if (o.distanceSq(x, z) <= (double) TerraRules.REACH * TerraRules.REACH) census(level, o);
    }

    // ---- looking ----------------------------------------------------------------------------------------------

    /** A planet's record, made if it has none. */
    static World world(MinecraftServer server, String planetId) {
        Voyage.Data d = Voyage.Data.get(server);
        World w = d.climates.get(planetId);
        if (w == null) {
            w = new World(planetId);
            d.climates.put(planetId, w);
        }
        if (w.climate == null) {
            Climate from = begin(server, planetId);
            int old = w.stage.ordinal();
            w.climate = from.raisedTo(old).withRooted(old);
            d.setDirty();
        }
        if (!w.round) {
            // Once, for a record saved before levels were one distance: a corner that counted then keeps its level, and
            // a planet that began at T1 still begins there. After this mark, a climate that falls stays fallen.
            if (Climate.start(w.climate.airStart(), w.climate.heatStart(), w.climate.ownWaterStart()).level() == 0) {
                Climate fresh = begin(server, planetId);
                if (fresh.level() > 0) w.climate = w.climate.withStarts(fresh.airStart(), fresh.heatStart());
            }
            if (w.climate.level() < w.stage.ordinal()) w.climate = w.climate.raisedTo(w.stage.ordinal());
            w.round = true;
            d.setDirty();
        }
        if (!w.wet) {
            // Once, for a record from before water: the planet's own.
            w.climate = w.climate.watered(begin(server, planetId).ownWater());
            w.wet = true;
            d.setDirty();
        }
        if (w.day < 0) w.day = WorldClock.day(server);
        return w;
    }

    /** A planet's level now. A planet nobody has worked on is Barren, and asking makes no record of it. */
    public static TerraRules.Stage stage(MinecraftServer server, String planetId) {
        World w = Voyage.Data.get(server).climates.get(planetId);
        return w == null ? TerraRules.Stage.BARREN : w.stage;
    }

    /** The level of the planet this is, or Barren anywhere else. */
    static TerraRules.Stage stageAt(ServerLevel level) {
        return Planets.entryAt(level).map(e -> stage(level.getServer(), e.getKey())).orElse(TerraRules.Stage.BARREN);
    }

    /** A planet's climate if anyone has worked on it, without making a record of it as {@link #climate} does. */
    public static Optional<Climate> worked(MinecraftServer server, String planetId) {
        World w = Voyage.Data.get(server).climates.get(planetId);
        return w == null ? Optional.empty() : Optional.of(w.climate);
    }

    public static Climate climate(MinecraftServer server, String planetId) {
        return world(server, planetId).climate;
    }

    /** A planet's climate as it is, or as it begins for a planet nobody has worked on: asking makes no record of it. */
    static Climate peek(MinecraftServer server, String planetId) {
        World w = Voyage.Data.get(server).climates.get(planetId);
        return w == null ? begin(server, planetId) : world(server, planetId).climate;
    }

    /** The number a planet's vents and new ground follow from. */
    static long seed(MinecraftServer server, String planetId) {
        return SpiceRules.mix(server.overworld().getSeed() ^ SpiceRules.mix(planetId.hashCode()));
    }

    public static Optional<Spice> spice(MinecraftServer server, String planetId) {
        return SpiceRules.of(planetId, server.overworld().getSeed());
    }

    /** Where a planet's spice vents are; none if it grows no spice. */
    public static List<int[]> vents(MinecraftServer server, String planetId) {
        Optional<Planet> planet = Planets.get(planetId);
        if (planet.isEmpty() || spice(server, planetId).isEmpty()) return List.of();
        return Vents.spots(seed(server, planetId), planet.get().edge(), planet.get().zones());
    }

    static TerraLook look(MinecraftServer server, String planetId) {
        return kind(server, planetId).orElseGet(() -> TerraLook.of(planetId, begin(server, planetId)));
    }

    /** What a generated planet's kind of world makes of it. One saved before planets had regions goes on as it began: ground of it may have turned. */
    private static Optional<TerraLook> kind(MinecraftServer server, String planetId) {
        return dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, planetId).filter(r -> !r.script().regions().isEmpty()).flatMap(r -> TerraLook.ofKind(r.kind()));
    }

    private static Climate begin(MinecraftServer server, String planetId) {
        List<String> hazards = Planets.get(planetId).map(Planet::hazards).orElse(List.of());
        double sea = dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, planetId).map(dev.primordia.core.galaxy.PlanetRecipe::seaShare).orElse(0.4);
        return kind(server, planetId).orElse(null) == TerraLook.HOT ? Climate.beginHot(planetId, hazards, sea) : Climate.begin(planetId, hazards, sea);
    }

    /** The planets whose water has moved from where it began, as {now, then}: how the map and the Deep colour them. */
    public static CompoundTag waters(MinecraftServer server) {
        CompoundTag out = new CompoundTag();
        Voyage.Data.get(server).climates.forEach((id, w) -> {
            if (w.climate != null && w.wet && w.climate.water() != w.climate.waterStart()) out.putIntArray(id, new int[]{w.climate.water(), w.climate.waterStart()});
        });
        return out;
    }

    /** A planet's water now and where it began, or nothing where it hasn't moved. */
    public static int[] waterOf(MinecraftServer server, String planetId) {
        var w = Voyage.Data.get(server).climates.get(planetId);
        return w == null || w.climate == null || !w.wet || w.climate.water() == w.climate.waterStart() ? new int[0] : new int[]{w.climate.water(), w.climate.waterStart()};
    }

    // ---- water ------------------------------------------------------------------------------------------------

    /** The y of the first block above the sea at a spot of a planet, or null for one with no sea of water. */
    @javax.annotation.Nullable static Integer seaAt(MinecraftServer server, String planetId, int x, int z) {
        Optional<dev.primordia.core.galaxy.PlanetRecipe> made = dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, planetId);
        int own;
        if (made.isPresent()) {
            if (!made.get().sea()) return null;
            own = made.get().seaLevel();
        } else {
            ServerLevel level = Planets.get(planetId).map(p -> server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(p.dimension())))).orElse(null);
            if (level == null || !(level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise)
                    || !noise.generatorSettings().value().defaultFluid().is(Blocks.WATER)) return null;
            own = noise.getSeaLevel();
        }
        return own + dev.primordia.neoforge.worldgen.Seas.shift(server, planetId, x, z);
    }

    /** Whether the sea stands in a colony's streets: it makes a quarter less until the water goes down. */
    static boolean flooded(MinecraftServer server, Outpost o) {
        World w = Voyage.Data.get(server).climates.get(o.planet());
        return w != null && w.climate != null && w.climate.water() > WaterRules.FLOOD
                && WaterRules.floods(w.climate.water(), o.y(), seaAt(server, o.planet(), o.x(), o.z()));
    }

    /** What the gauge asks of land made from now on. */
    private static int seaShift(World w) {
        return WaterRules.shift(w.climate.water(), w.climate.waterStart());
    }

    /** The planet's water has moved: new land, the sky, the grass and the colonies on the shore are told. */
    private static void water(MinecraftServer server, World w) {
        int now = w.climate.water(), was = w.told;
        if (now == was) return;
        w.told = now;
        dev.primordia.neoforge.worldgen.Seas.follow(server, w.planet, seaShift(w));
        Tinting.showAll(server, w.planet);
        if (was < 0 || was > WaterRules.FLOOD == now > WaterRules.FLOOD) return;
        for (Outpost o : colonies(server, w.planet)) {
            if (!WaterRules.floods(WaterRules.FLOOD + 1, o.y(), seaAt(server, o.planet(), o.x(), o.z()))) continue;
            boolean in = now > WaterRules.FLOOD;
            Outposts.town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), in ? Notify.Tone.DANGER : Notify.Tone.NEWS,
                    in ? "voyage.climate.flooded" : "voyage.climate.drained", name(w.planet)));
        }
    }

    /** Every team's colonies on a planet, the oldest first. */
    public static List<Outpost> colonies(MinecraftServer server, String planetId) {
        return TerraRules.inOrder(Voyage.Data.get(server).allOutposts().stream().filter(o -> o.planet().equals(planetId)).toList());
    }

    static boolean awake(MinecraftServer server, Outpost o) {
        return HomeStar.awake(colonies(server, o.planet()), o, stage(server, o.planet()), homeStar(o.planet()));
    }

    /** Whether this is a planet of the home star, where each town has colony room of its own ({@link HomeStar}). */
    static boolean homeStar(String planetId) {
        Planet planet = Planets.all().get(planetId); // the home star's planets all have a file: one made while the server runs is another star's
        return planet != null && planet.starRole() == dev.primordia.core.galaxy.Star.Role.HOME;
    }

    /** The home star's planets that can be landed on, by id. */
    static Set<String> homePlanets() {
        Set<String> out = new java.util.TreeSet<>();
        Planets.all().forEach((id, p) -> { if (p.reachable() && homeStar(id)) out.add(id); });
        return out;
    }

    /** Whether a planet never slips: one of the home star's that towns share ({@link HomeStar#shared}). */
    static boolean steady(MinecraftServer server, String planetId) {
        return homeStar(planetId) && HomeStar.shared(colonies(server, planetId));
    }

    /** Whether another team lives on a planet whose work this one may not undo. */
    static boolean neighbours(MinecraftServer server, String planet, UUID team) {
        return colonies(server, planet).stream().anyMatch(o -> spared(server, o.town(), team));
    }

    /** Whether a town's work is safe from this team: always, but in a war while someone of theirs is online. */
    private static boolean spared(MinecraftServer server, UUID theirs, UUID team) {
        if (theirs.equals(team)) return false;
        boolean war = TownWars.switchOn() && TownWars.war(server, team, theirs).isPresent();
        boolean online = TownSavedData.get(server).get(theirs).map(t -> anyOnline(server, RivalCities.members(server, t))).orElse(false);
        return Climate.spares(war, online);
    }

    /** Whether a device belongs to a neighbour at the home star, who still has a colony there: nobody else takes it away. */
    static boolean keepsDevice(ServerPlayer p, BlockPos pos) {
        World w = Terraform.joined(p.serverLevel(), pos).orElse(null);
        if (w == null || !homeStar(w.planet)) return false;
        UUID theirs = w.devices.stream().filter(d -> d.pos() == pos.asLong()).findFirst().orElseThrow().town();
        return colonies(p.server, w.planet).stream().anyMatch(o -> o.town().equals(theirs)) && spared(p.server, theirs, team(p));
    }

    private static UUID team(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).map(Town::id).orElse(p.getUUID());
    }

    /**
     * Whether a creature must stay where it is: at the home star, with a neighbour on the planet, taking it would empty
     * a row that the planet's level stands on. It goes by the last count, and a lift counts the land again.
     */
    static boolean holdsLevel(ServerPlayer p, LivingEntity e) {
        if (!(e.level() instanceof ServerLevel level)) return false;
        String planet = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
        World w = homeStar(planet) ? Voyage.Data.get(p.server).climates.get(planet) : null;
        if (w == null || w.climate == null || w.stage == TerraRules.Stage.BARREN) return false;
        Life life = life(e).orElse(null);
        if (life == null || !neighbours(p.server, planet, team(p))) return false;
        Map<String, FoodWeb.Census> after = new HashMap<>(w.lands);
        for (Outpost o : colonies(p.server, planet))
            if (o.distanceSq(e.getX(), e.getZ()) <= (double) TerraRules.REACH * TerraRules.REACH)
                after.computeIfPresent(landKey(o), (k, c) -> c.without(life.species, life.role));
        int now = w.climate.held(w.rows()), then = w.climate.held(Math.max(w.granted, FoodWeb.filled(FoodWeb.rows(after.values()))));
        return then < now && then < w.stage.ordinal();
    }

    /** Everyone in a town with a colony on a planet, once each. */
    static Set<UUID> settlers(MinecraftServer server, String planetId) {
        Set<UUID> out = new LinkedHashSet<>();
        for (Outpost o : colonies(server, planetId)) Outposts.town(server, o).ifPresent(t -> out.addAll(RivalCities.members(server, t)));
        return out;
    }

    static boolean anyOnline(MinecraftServer server, Iterable<UUID> who) {
        for (UUID u : who) if (server.getPlayerList().getPlayer(u) != null) return true;
        return false;
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    /** Runs every planet's dawns that have come since it was last looked at. */
    static void tick(MinecraftServer server) {
        long today = WorldClock.day(server);
        Set<String> planets = new LinkedHashSet<>(Voyage.Data.get(server).climates.keySet());
        for (Outpost o : Voyage.Data.get(server).allOutposts()) planets.add(o.planet());
        for (String id : planets) {
            World w = world(server, id);
            if (today <= w.day) continue;
            long days = today - w.day;
            w.day = today;
            dawn(server, w, days, anyOnline(server, settlers(server, id)));
        }
    }

    static void dawn(MinecraftServer server, World w, long days, boolean attended) {
        int rows = w.rows();
        boolean steady = steady(server, w.planet);
        if (steady) w.climate = w.climate.steady();
        boolean before = w.climate.slipping(rows);
        // What the day's fighting did comes first, so the devices work on the world as it was left.
        var marks = w.marks.dawn();
        Climate fought = w.climate.moved(marks.by());
        boolean worse = fought.level() < w.climate.level();
        TerraRules.Stage stage = w.stage;
        w.climate = fought.dawn(w.kinds(), rows, days, attended && !steady);
        if (!before && w.climate.slipping(rows)) tell(server, w.planet, Notify.Tone.DANGER, "voyage.climate.slipping", name(w.planet), rows + 1);
        settle(server, w);
        if (worse && w.stage.ordinal() < stage.ordinal())
            for (UUID team : marks.teams()) EmpireHails.deed(server, team, dev.primordia.core.voyage.EmpireDeeds.WORLD_LOWERED);
    }

    /** Works out the level again, and if it changed tells the settlers and turns the ground. */
    static void settle(MinecraftServer server, World w) {
        Voyage.Data.get(server).setDirty();
        TerraRules.Stage was = w.stage, now = TerraRules.settle(was, w.climate, w.rows());
        w.stage = now;
        water(server, w);
        TerraChunks.refresh(server, w.planet); // even at the same level: soil forms by a colony before the level itself comes
        if (now == was) return;
        boolean rose = now.ordinal() > was.ordinal();
        Tinting.showAll(server, w.planet);
        tell(server, w.planet, rose ? Notify.Tone.NEWS : Notify.Tone.DANGER, rose ? "voyage.climate.rose" : "voyage.climate.fell", name(w.planet), now.title, now.gives(homeStar(w.planet)));
        if (!rose) return;
        VoyageMoments.rose(server, w.planet, now);
        for (UUID u : settlers(server, w.planet)) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p == null) continue;
            for (int level = was.ordinal() + 1; level <= now.ordinal(); level++)
                NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.WORLD_RAISED, w.planet + "|" + level));
            if (now == TerraRules.Stage.LIVING) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.WORLD_LIVING, w.planet));
        }
    }

    /**
     * An empire has raised this world: its air and heat are what Spore's empires leave, and the life there holds them.
     * Nothing changes on a planet a town has a colony on or has worked on.
     */
    static void raise(MinecraftServer server, String planetId) {
        World w = world(server, planetId);
        if (!colonies(server, planetId).isEmpty() || !w.devices.isEmpty() || !w.pushes.isEmpty() || w.climate.level() >= w.climate.raisedByEmpire().level()) return;
        w.climate = w.climate.raisedByEmpire();
        settle(server, w);
    }

    /** A planet drops one level, as when a sick colony world loses a species (Sicknesses): its climate falls back with it. One that never slips keeps its level. */
    static void dropLevel(MinecraftServer server, String planetId) {
        World w = world(server, planetId);
        if (w.stage == TerraRules.Stage.BARREN || steady(server, planetId)) return;
        w.climate = w.climate.fellTo(w.stage.ordinal() - 1);
        settle(server, w);
    }

    static void tell(MinecraftServer server, String planetId, Notify.Tone tone, String key, Object... args) {
        Notify.chatAll(server, settlers(server, planetId), tone, key, args);
    }

    static String name(String planetId) {
        Optional<String> known = Planets.get(planetId).map(Planet::name);
        MinecraftServer server = known.isPresent() ? null : net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return known.orElse(planetId);
        // A star that is sold to, or a planet nobody has been on.
        if (planetId.startsWith(Galaxies.STAR)) return Galaxies.starTarget(planetId).map(a -> Errands.star(server, a)).orElse(planetId);
        return dev.primordia.core.galaxy.PlanetId.ofDimension(planetId).flatMap(id -> Landings.star(server, planetId)
                .filter(s -> id.index() < dev.primordia.core.galaxy.StarSystem.of(s).worlds().size()).map(s -> dev.primordia.core.galaxy.StarPlanets.name(s, id.index()))).orElse(planetId);
    }

    // ---- counting life ----------------------------------------------------------------------------------------

    static String landKey(Outpost o) {
        return o.town() + "|" + o.key();
    }

    /**
     * Counts what grows and lives in a colony's land, if all of it is loaded, and remembers it. The ground is read from
     * the height map, so the cost is one or two blocks a column.
     */
    static void census(ServerLevel level, Outpost o) {
        int r = TerraRules.REACH;
        for (int cx = (o.x() - r) >> 4; cx <= (o.x() + r) >> 4; cx++)
            for (int cz = (o.z() - r) >> 4; cz <= (o.z() + r) >> 4; cz++) if (!level.hasChunk(cx, cz)) return;
        Map<FoodWeb.Plant, Integer> plants = new HashMap<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = o.x() - r; x <= o.x() + r; x++)
            for (int z = o.z() - r; z <= o.z() + r; z++)
                if (o.distanceSq(x, z) <= (double) r * r) plantAt(level, at, x, z).ifPresent(p -> plants.merge(p, 1, Integer::sum));
        Map<FoodWeb.Size, List<FoodWeb.Count>> bySize = new java.util.EnumMap<>(FoodWeb.Size.class);
        plants.forEach((p, n) -> bySize.computeIfAbsent(p.size(), k -> new ArrayList<>()).add(new FoodWeb.Count(p.species(), plantName(p), n)));

        Map<String, FoodWeb.Count> grazers = new java.util.TreeMap<>(), hunters = new java.util.TreeMap<>();
        int gatherers = 0, stalkers = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(Outposts.pos(o)).inflate(r, 80, r), LivingEntity::isAlive)) {
            if (o.distanceSq(e.getX(), e.getZ()) > (double) r * r) continue;
            Life life = life(e).orElse(null);
            if (life == null) continue;
            if (life.role.equals(Roles.GATHERER)) gatherers++;
            if (life.role.equals(Roles.HUNTER)) stalkers++;
            if (life.grazes) add(grazers, life.species, life.name);
            if (life.hunts) add(hunters, life.species, life.name);
        }
        remember(level.getServer(), o, new FoodWeb.Census(bySize, List.copyOf(grazers.values()), List.copyOf(hunters.values()), gatherers, stalkers));
    }

    /** What one creature counts as: one of a herd, by its species, or a resident with a role, which stands in for one. */
    private record Life(String species, String name, boolean grazes, boolean hunts, String role) {}

    /** What a creature counts as in a colony's land, if it counts. */
    private static Optional<Life> life(LivingEntity e) {
        if (e instanceof CreatureEntity c) {
            if (c.genome().isEmpty() || c.isApex() || ColonyThreats.isRaider(c)) return Optional.empty();
            if (c.isTame()) {
                // A companion on the move isn't settled here. One at work is a resident, not a herd.
                String role = TribeRoles.tribeOf(c).map(t -> TribeRoles.roleOf(t, c.getUUID())).orElseGet(() -> PlanetNests.stands(c));
                if (role.equals(Roles.GATHERER) || role.equals(Roles.HUNTER)) return Optional.of(new Life("", "", false, false, role));
                if (c.order() == dev.primordia.core.companion.Order.FOLLOW || c.order() == dev.primordia.core.companion.Order.HUNT) return Optional.empty();
            }
            if (c.getPersistentData().contains(Outposts.TAG)) return Optional.empty(); // the colony's own kin
            return Optional.of(new Life(c.genome().get().id().toString(), c.speciesName(), c.diet().eatsPlants(), c.diet().eatsMeat(), ""));
        }
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        return FoodWeb.hunts(id).map(hunts -> new Life(id, e.getType().getDescription().getString(), !hunts, hunts, ""));
    }

    static void remember(MinecraftServer server, Outpost o, FoodWeb.Census counted) {
        World w = world(server, o.planet());
        int rows = w.rows();
        FoodWeb.Census had = w.lands.put(landKey(o), counted);
        if (counted.equals(had)) return;
        settle(server, w);
        if (had != null && w.rows() > rows) ColonyLessons.raising(server, o); // the first count is what grew there anyway
    }

    private static void add(Map<String, FoodWeb.Count> to, String species, String name) {
        FoodWeb.Count had = to.get(species);
        to.put(species, new FoodWeb.Count(species, name, had == null ? 1 : had.n() + 1));
    }

    /** The plant growing on a column's ground, if one that counts does. */
    private static Optional<FoodWeb.Plant> plantAt(ServerLevel level, BlockPos.MutableBlockPos at, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        Optional<FoodWeb.Plant> on = plant(level.getBlockState(at.set(x, y, z)));
        if (on.isPresent()) return on;
        BlockState top = level.getBlockState(at.set(x, y - 1, z));
        Optional<FoodWeb.Plant> p = plant(top);
        if (p.isEmpty() || !top.is(BlockTags.LOGS)) return p;
        // A log is a tree if it holds leaves up and stands in soil: not a house's corner post.
        if (!level.getBlockState(at.set(x, y, z)).is(BlockTags.LEAVES)) return Optional.empty();
        int down = y - 1;
        while (level.getBlockState(at.set(x, down, z)).is(top.getBlock())) down--;
        return level.getBlockState(at).is(BlockTags.DIRT) ? p : Optional.empty();
    }

    /** What plant a block is: one of the game's own by name, a mod's by its tag. */
    static Optional<FoodWeb.Plant> plant(BlockState s) {
        if (s.isAir()) return Optional.empty();
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        Optional<FoodWeb.Plant> known = FoodWeb.plant(id);
        if (known.isPresent() || id.startsWith("minecraft:")) return known;
        if (s.is(BlockTags.SMALL_FLOWERS)) return Optional.of(new FoodWeb.Plant(id, FoodWeb.Size.SMALL));
        if (s.is(BlockTags.TALL_FLOWERS)) return Optional.of(new FoodWeb.Plant(id, FoodWeb.Size.BUSH));
        if (s.is(BlockTags.SAPLINGS)) return Optional.of(new FoodWeb.Plant(id, FoodWeb.Size.TREE));
        return Optional.empty();
    }

    private static String plantName(FoodWeb.Plant p) {
        if (p.size() == FoodWeb.Size.TREE && p.species().startsWith("minecraft:")) {
            String wood = p.species().substring(10).replace('_', ' ');
            return Character.toUpperCase(wood.charAt(0)) + wood.substring(1);
        }
        Block b = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(p.species()));
        return b == Blocks.AIR ? p.species() : b.getName().getString();
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static ListTag write(Map<String, World> worlds) {
        ListTag out = new ListTag();
        for (World w : worlds.values()) {
            CompoundTag t = new CompoundTag();
            t.putString("Planet", w.planet);
            t.putInt("Level", w.stage.ordinal());
            t.putBoolean("Round", w.round);
            t.putBoolean("Wet", w.wet);
            t.putLong("Day", w.day);
            t.putInt("Granted", w.granted);
            if (w.climate != null) {
                t.putIntArray("Gauges", new int[]{w.climate.air(), w.climate.heat(), w.climate.ownWater(),
                        w.climate.airStart(), w.climate.heatStart(), w.climate.ownWaterStart()});
                t.putInt("Unfilled", w.climate.unfilled());
                t.putInt("Rooted", w.climate.rooted());
                t.putInt("Resting", w.climate.resting());
            }
            ListTag devices = new ListTag();
            for (Stand s : w.devices) {
                CompoundTag e = new CompoundTag();
                e.putLong("Pos", s.pos());
                e.putString("Kind", s.kind().id);
                e.putUUID("Town", s.town());
                devices.add(e);
            }
            t.put("Devices", devices);
            ListTag pushes = new ListTag();
            for (Pushed x : w.pushes) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Team", x.team());
                e.putString("Gauge", x.gauge());
                e.putLong("Day", x.day());
                pushes.add(e);
            }
            t.put("Pushes", pushes);
            t.put("Owed", dev.primordia.neoforge.save.SaveFormats.doubles(w.marks.owed()));
            ListTag marks = new ListTag();
            w.marks.today().forEach((team, sum) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Team", team);
                e.put("Sum", dev.primordia.neoforge.save.SaveFormats.doubles(sum));
                marks.add(e);
            });
            t.put("Marks", marks);
            t.putIntArray("Marked", w.marks.last());
            t.putIntArray("Tint", new int[]{w.tint.sky(), w.tint.water(), w.tint.strength()});
            t.putLong("TintDay", w.tintDay);
            ListTag lands = new ListTag();
            w.lands.forEach((key, c) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Colony", key);
                c.plants().forEach((size, list) -> e.put(size.name(), counts(list)));
                e.put("Grazers", counts(c.grazers()));
                e.put("Hunters", counts(c.hunters()));
                e.putInt("GathererKin", c.gatherers());
                e.putInt("HunterKin", c.stalkers());
                lands.add(e);
            });
            t.put("Lands", lands);
            out.add(t);
        }
        return out;
    }

    static void read(ListTag list, Map<String, World> into) {
        for (Tag x : list) {
            CompoundTag t = (CompoundTag) x;
            World w = new World(t.getString("Planet"));
            w.stage = TerraRules.Stage.of(t.getInt("Level"));
            w.round = t.getBoolean("Round");
            w.wet = t.getBoolean("Wet");
            w.day = t.getLong("Day");
            w.granted = t.getInt("Granted");
            int[] g = t.getIntArray("Gauges");
            if (g.length == 6) w.climate = new Climate(g[0], g[1], g[2], g[3], g[4], g[5], t.getInt("Unfilled"), t.getInt("Rooted"), t.getInt("Resting"));
            for (Tag y : t.getList("Devices", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) y;
                Climate.Device.byId(e.getString("Kind")).ifPresent(k -> w.devices.add(new Stand(e.getLong("Pos"), k, e.getUUID("Town"))));
            }
            for (Tag y : t.getList("Pushes", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) y;
                w.pushes.add(new Pushed(e.getUUID("Team"), e.getString("Gauge"), e.getLong("Day")));
            }
            Map<UUID, double[]> marks = new LinkedHashMap<>();
            for (Tag y : t.getList("Marks", Tag.TAG_COMPOUND)) marks.put(((CompoundTag) y).getUUID("Team"), doubles(((CompoundTag) y).getList("Sum", Tag.TAG_DOUBLE)));
            w.marks = dev.primordia.core.voyage.Marks.of(doubles(t.getList("Owed", Tag.TAG_DOUBLE)), marks, t.getIntArray("Marked"));
            int[] tint = t.getIntArray("Tint");
            if (tint.length == 3) w.tint = new dev.primordia.core.voyage.PlanetTint(tint[0], tint[1], tint[2]);
            w.tintDay = t.getLong("TintDay");
            for (Tag y : t.getList("Lands", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) y;
                Map<FoodWeb.Size, List<FoodWeb.Count>> plants = new java.util.EnumMap<>(FoodWeb.Size.class);
                for (FoodWeb.Size s : FoodWeb.Size.values()) plants.put(s, counts(e.getList(s.name(), Tag.TAG_COMPOUND)));
                w.lands.put(e.getString("Colony"), new FoodWeb.Census(plants, counts(e.getList("Grazers", Tag.TAG_COMPOUND)),
                        counts(e.getList("Hunters", Tag.TAG_COMPOUND)), e.getInt("GathererKin"), e.getInt("HunterKin")));
            }
            into.put(w.planet, w);
        }
    }

    private static double[] doubles(ListTag list) {
        double[] out = new double[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.getDouble(i);
        return out;
    }

    private static ListTag counts(List<FoodWeb.Count> list) {
        ListTag out = new ListTag();
        for (FoodWeb.Count c : list) {
            CompoundTag e = new CompoundTag();
            e.putString("Species", c.species());
            e.putString("Name", c.name());
            e.putInt("N", c.n());
            out.add(e);
        }
        return out;
    }

    private static List<FoodWeb.Count> counts(ListTag list) {
        List<FoodWeb.Count> out = new ArrayList<>();
        for (Tag x : list) out.add(new FoodWeb.Count(((CompoundTag) x).getString("Species"), ((CompoundTag) x).getString("Name"), ((CompoundTag) x).getInt("N")));
        return out;
    }

    // ---- /primordia space climate -----------------------------------------------------------------------------

    static final List<String[]> HELP = List.of(
            new String[]{"space climate show", "this planet's air, heat, water, rows of life and level"},
            new String[]{"space climate set <air> <heat> [water]", "set this planet's gauges (0 to 100, best at 50)"},
            new String[]{"space climate rows <0-3>", "count this many rows of life as filled here"},
            new String[]{"space climate dawn [n]", "run n dawns for this planet and its colonies now"},
            new String[]{"space climate threat <raid|blight>", "send trouble to your nearest colony here"});

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(Commands.literal("space").then(Commands.literal("climate")
                .then(Commands.literal("show").executes(c -> show(c.getSource())))
                .then(Commands.literal("set").then(Commands.argument("air", IntegerArgumentType.integer(0, 100))
                        .then(Commands.argument("heat", IntegerArgumentType.integer(0, 100)).executes(c -> change(c.getSource(),
                                        w -> w.climate = w.climate.withGauges(IntegerArgumentType.getInteger(c, "air"), IntegerArgumentType.getInteger(c, "heat"), w.climate.ownWater())))
                                .then(Commands.argument("water", IntegerArgumentType.integer(0, 100)).executes(c -> change(c.getSource(),
                                        w -> w.climate = w.climate.withGauges(IntegerArgumentType.getInteger(c, "air"), IntegerArgumentType.getInteger(c, "heat"),
                                                IntegerArgumentType.getInteger(c, "water"))))))))
                .then(Commands.literal("rows").then(Commands.argument("n", IntegerArgumentType.integer(0, 3)).executes(c -> change(c.getSource(),
                        w -> w.granted = IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("dawn").executes(c -> dawns(c.getSource(), 1))
                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 100)).executes(c -> dawns(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("threat")
                        .then(Commands.literal("gloam").executes(c -> threat(c.getSource(), dev.primordia.core.voyage.Threats.Kind.GLOAM)))
                        .then(Commands.literal("raid").executes(c -> threat(c.getSource(), dev.primordia.core.voyage.Threats.Kind.RAID)))
                        .then(Commands.literal("blight").executes(c -> threat(c.getSource(), dev.primordia.core.voyage.Threats.Kind.BLIGHT)))))));
    }

    private static Optional<World> here(CommandSourceStack s) {
        Optional<World> w = Planets.entryAt(s.getLevel()).map(p -> world(s.getServer(), p.getKey()));
        if (w.isEmpty()) s.sendFailure(Component.literal("You are not on a planet"));
        return w;
    }

    private static int show(CommandSourceStack s) {
        Optional<World> found = here(s);
        if (found.isEmpty()) return 0;
        World w = found.get();
        s.sendSuccess(() -> Component.literal(name(w.planet) + ": T" + w.stage.ordinal() + " " + w.stage.title + ". Air " + w.climate.air() + ", heat " + w.climate.heat() + ", water " + w.climate.water()
                + " (climate T" + w.climate.level() + "). Rows filled " + w.rows() + ". Devices " + w.climate.working(w.kinds()).size() + " of " + w.devices.size()
                + " working. Colonies " + colonies(s.getServer(), w.planet).size() + " of " + w.stage.colonies + (homeStar(w.planet) ? " for each town." : ".")), false);
        return 1;
    }

    private static int change(CommandSourceStack s, java.util.function.Consumer<World> how) {
        Optional<World> w = here(s);
        if (w.isEmpty()) return 0;
        how.accept(w.get());
        settle(s.getServer(), w.get());
        return show(s);
    }

    private static int dawns(CommandSourceStack s, int n) {
        Optional<World> w = here(s);
        if (w.isEmpty()) return 0;
        for (int i = 0; i < n; i++) forTestsDawn(s.getServer(), w.get().planet, true);
        return show(s);
    }

    private static int threat(CommandSourceStack s, dev.primordia.core.voyage.Threats.Kind kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        Optional<Outpost> o = Outposts.here(p, p.level());
        if (o.isEmpty()) {
            s.sendFailure(Component.literal("Your town has no colony here"));
            return 0;
        }
        ColonyThreats.strike(s.getServer(), o.get(), kind);
        return 1;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** One dawn for a planet and its colonies, now. */
    public static void forTestsDawn(MinecraftServer server, String planetId, boolean attended) {
        dawn(server, world(server, planetId), 1, attended);
        for (Outpost o : colonies(server, planetId)) Outposts.forTestsDawn(server, o, 1);
    }

    public static void forTestsSet(MinecraftServer server, String planetId, int air, int heat, int rows) {
        World w = world(server, planetId);
        w.climate = w.climate.withGauges(air, heat, Climate.BEST);
        w.granted = rows;
        settle(server, w);
    }

    /** Moves a planet's water and nothing else. */
    public static void forTestsWater(MinecraftServer server, String planetId, int water) {
        World w = world(server, planetId);
        w.climate = w.climate.withGauges(w.climate.air(), w.climate.heat(), water);
        settle(server, w);
    }

    public static boolean forTestsFlooded(MinecraftServer server, Outpost o) {
        return flooded(server, o);
    }

    /** Brings a planet straight to a level and holds it there. */
    public static void forTestsLevel(MinecraftServer server, String planetId, int level) {
        World w = world(server, planetId);
        Climate from = Climate.start(w.climate.airStart(), w.climate.heatStart(), w.climate.ownWaterStart());
        w.climate = from.raisedTo(level);
        w.granted = level;
        w.stage = TerraRules.Stage.of(level);
        settle(server, w);
    }

    public static void forTestsCensus(MinecraftServer server, Outpost o, FoodWeb.Census c) {
        remember(server, o, c);
    }

    public static FoodWeb.Census forTestsCount(ServerLevel level, Outpost o) {
        census(level, o);
        return world(level.getServer(), o.planet()).lands.getOrDefault(landKey(o), FoodWeb.Census.NONE);
    }

    /** Stands a device for a planet without a block. */
    public static void forTestsDevice(MinecraftServer server, String planetId, Climate.Device kind) {
        World w = world(server, planetId);
        w.devices.add(new Stand(1000 + w.devices.size(), kind, new UUID(0, 0)));
    }

    public static boolean forTestsAwake(MinecraftServer server, Outpost o) {
        return awake(server, o);
    }

    public static boolean forTestsHoldsLevel(ServerPlayer p, LivingEntity e) {
        return holdsLevel(p, e);
    }

    public static void forTestsStrike(MinecraftServer server, Outpost o, dev.primordia.core.voyage.Threats.Kind kind) {
        ColonyThreats.strike(server, o, kind);
    }

    public static int forTestsDevices(MinecraftServer server, String planetId) {
        return world(server, planetId).devices.size();
    }

    /** A planet's record as a save from before round levels left it: unmarked, at these gauges and this stage. */
    public static void forTestsOldRecord(MinecraftServer server, String planetId, int air, int heat, int stage) {
        World w = new World(planetId);
        w.climate = Climate.start(air, heat);
        w.stage = TerraRules.Stage.of(stage);
        w.round = false;
        w.wet = false;
        Voyage.Data.get(server).climates.put(planetId, w);
        Voyage.Data.get(server).setDirty();
    }

    /** Whether a planet's record, written out and read back, is marked as moved across to round levels. */
    public static boolean forTestsRoundAfterReload(MinecraftServer server, String planetId) {
        World w = Voyage.forTestsReload(server).climates.get(planetId);
        return w != null && w.round;
    }

    /** Forgets a planet's climate, so tests start clean. */
    public static void forTestsForget(MinecraftServer server, String planetId) {
        if (Voyage.Data.get(server).climates.remove(planetId) != null) Voyage.Data.get(server).setDirty();
        TerraChunks.refresh(server, planetId);
    }
}
