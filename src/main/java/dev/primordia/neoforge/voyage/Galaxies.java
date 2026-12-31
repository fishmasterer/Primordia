package dev.primordia.neoforge.voyage;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarChart;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The galaxy in the world: which stars each team has charted, who charted each first, and the hop to a star. The
 * stars come from the world seed ({@link Galaxy}) and only addresses are saved. The rules are in {@code core.galaxy}.
 *
 * <p>Until ships fly in space, hopping to a star keeps the ship's body where it is and puts its pilot "in orbit": the
 * map stays open on that star, further hops and landings count from it, and flying back below the clouds ends it.
 */
public final class Galaxies {
    private Galaxies() {}

    /** A jump target that is a star: this and its address. Planet ids can't hold the character. */
    public static final String STAR = "#";

    /** The star a pilot orbits, and the ship body they did it in. */
    private record Orbit(UUID ship, int star) {}

    private static final ServerScoped<Map<UUID, Orbit>> orbits = ServerScoped.perPlayer(HashMap::new); // memory-only: the sky you log in under is the one your ship is really in
    /** The galaxy once worked out (one entry). */
    private static final ServerScoped<Map<String, Galaxy>> made = ServerScoped.of(HashMap::new); // memory-only: worked out from the seed

    static void register() {
        // Before anyone builds a pad, so only teams from before the galaxy are given the Home Cluster.
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> Data.get(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Galaxies::commands);
    }

    public static Galaxy galaxy(MinecraftServer server) {
        return made.get().computeIfAbsent("", k -> {
            // The Reach a world has is never taken from it, whatever the config says now; the config can only add to it.
            Data d = Data.get(server);
            Galaxy g = Galaxy.reaching(server.overworld().getSeed(), d.size, d.reach, PrimordiaConfig.get(PrimordiaConfig.GALAXY_REACH));
            d.reach(g.shells());
            return g;
        });
    }

    /** Whose map a player uses: their town's, or their own while they have none. */
    public static UUID team(ServerPlayer p) {
        return Voyage.town(p).map(dev.primordia.core.civ.Town::id).orElse(p.getUUID());
    }

    // ---- where the ship is ------------------------------------------------------------------------------------

    /** The star this pilot orbits after a hop, while they stay in that ship. */
    public static Optional<Star> orbiting(ServerPlayer p) {
        if (Deep.is(p.level())) return Deep.systemOf(p); // among its planets, all of them a flight away
        Orbit o = orbits.get().get(p.getUUID());
        if (o == null) return Optional.empty();
        if (Jumps.piloting(p).filter(s -> s.getUUID().equals(o.ship())).isEmpty()) {
            orbits.get().remove(p.getUUID());
            return Optional.empty();
        }
        return galaxy(p.server).star(o.star());
    }

    /** Ends an orbit. Whether there was one. */
    public static boolean leaveOrbit(ServerPlayer p) {
        return orbits.get().remove(p.getUUID()) != null;
    }

    /** The star a player is at: the one they orbit, else the one whose planet they are on, else home. */
    public static Star at(ServerPlayer p) {
        return orbiting(p).or(() -> Landings.star(p.server, Planets.dim(p.level()))).orElseGet(() -> galaxy(p.server).role(Planets.at(p.level()).map(Planet::starRole).orElse(Star.Role.HOME)));
    }

    /** What going down to a planet costs from where the ship is. */
    public static int planetCost(ServerPlayer p, String id, Planet planet) {
        Optional<Star> own = Landings.star(p.server, id);
        if (own.isPresent()) return orbiting(p).filter(own.get()::equals).isPresent() ? 0 : DriveRange.cost(at(p).distance(own.get()));
        Star to = galaxy(p.server).role(planet.starRole());
        if (planet.ring() == 0) return orbiting(p).filter(to::equals).isPresent() ? 0 : DriveRange.cost(at(p).distance(to)); // the Kiln costs what the last hop does
        return DriveRange.planetCost(PlanetRules.fuel(id, planet), at(p).distance(to), orbiting(p).filter(to::equals).isPresent());
    }

    /** Whether this pilot's ship makes the hop from a star to a planet's. */
    public static boolean reaches(ServerPlayer p, Star from, Planet planet) {
        Star to = galaxy(p.server).role(planet.starRole());
        return from.distance(to) <= galaxy(p.server).coreSpace().reach(from, to, Jumps.reach(p), Jumps.drive(p));
    }

    // ---- hopping and charting ---------------------------------------------------------------------------------

    /** The star a jump target names, if it names one. */
    public static Optional<Integer> starTarget(String target) {
        if (!target.startsWith(STAR)) return Optional.empty();
        try {
            return Optional.of(Integer.parseInt(target.substring(STAR.length())));
        } catch (NumberFormatException e) {
            return Optional.of(-1); // a star that isn't there: refused
        }
    }

    public static Map<Integer, Charting.State> known(ServerPlayer p) {
        Map<Integer, Charting.State> known = Charting.known(galaxy(p.server), Data.get(p.server).charted(team(p)), Charting.sight(Jumps.drive(p)));
        // Stars an empire told the town of are on its map, as lights it has not been to.
        Voyage.town(p).ifPresent(t -> Talks.told(p.server, t.id()).forEach(a -> known.putIfAbsent(a, Charting.State.SEEN)));
        return known;
    }

    /** The hop, server side: checks it, takes the fuel, charts the star and opens the map on it. */
    static boolean hop(ServerPlayer p, int address) {
        Optional<ShipEntity> ship = Jumps.piloting(p);
        Voyage.Data v = Voyage.Data.get(p.server);
        Optional<ShipRecord> rec = Voyage.flown(p);
        Star from = at(p), to = galaxy(p.server).star(address).orElse(null);
        double reach = to == null ? 0 : galaxy(p.server).coreSpace().reach(from, to, Jumps.reach(p), Jumps.drive(p));
        Optional<Charting.Refusal> no = Charting.refusal(ship.isPresent() && rec.isPresent(),
                ship.map(s -> s.getY() >= PlanetRules.CHART_ALTITUDE - 16).orElse(false), from, to,
                known(p).getOrDefault(address, Charting.State.UNKNOWN), reach, rec.map(ShipRecord::fuel).orElse(0));
        if (no.isEmpty() && to != null && to.role() != Star.Role.HOME && StoryFlights.grounded(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.flight.no_drive");
            return false;
        }
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hop." + no.get().name().toLowerCase(java.util.Locale.ROOT));
            return false;
        }
        v.putShip(rec.get().withFuel(rec.get().fuel() - DriveRange.cost(from.distance(to))));
        orbits.get().put(p.getUUID(), new Orbit(ship.get().getUUID(), address));
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, ship.get().getX(), ship.get().getY() + 0.5, ship.get().getZ(), 60, 1.5, 1, 1.5, 0.15);
        p.serverLevel().playSound(null, ship.get().blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.6f, 1.6f);
        chartStar(p, ship.get().getPassengers(), to);
        Net.send(p, new VoyagePayloads.Chart(Jumps.chart(p, ship.get())));
        Landings.scanFor(p);
        return true;
    }

    /** Charts a star for the team of everyone aboard. Each of them did it, for the badges ({@link Deeds}). */
    public static void chartStar(ServerPlayer pilot, Collection<? extends Entity> aboard, Star star) {
        Data d = Data.get(pilot.server);
        Set<ServerPlayer> crew = new java.util.LinkedHashSet<>(List.of(pilot));
        for (Entity e : aboard) if (e instanceof ServerPlayer sp) crew.add(sp);
        boolean fresh = false;
        for (ServerPlayer sp : crew) fresh |= d.chart(team(sp), star.address());
        boolean home = star.role() == Star.Role.HOME; // everyone starts there: no credit and no pay
        if (home) return;
        First first = d.first.get(star.address());
        // Stars given to old worlds have no first charter: whoever goes there next is written down.
        if (first == null) {
            d.setFirst(star.address(), new First(pilot.getGameProfile().getName(), WorldClock.day(pilot.server)));
            for (ServerPlayer sp : crew) NeoForge.EVENT_BUS.post(new DeedEvent(sp, DeedEvent.FIRST_CHART, String.valueOf(star.address())));
            for (ServerPlayer sp : crew) Notify.toast(sp, "voyage.toast.charted", Notify.text("voyage.hop.first", star.name()));
        } else if (fresh) {
            for (ServerPlayer sp : crew) Notify.news(sp, Notify.Tone.NOTE, "voyage.hop.charted", star.name(), first.player(), first.day());
        }
        for (ServerPlayer sp : crew) NeoForge.EVENT_BUS.post(new DeedEvent(sp, DeedEvent.STAR_CHARTED, String.valueOf(star.address())));
        if ((first == null || fresh) && Cargo.shipOf(pilot).filter(s -> AddOns.has(s, dev.primordia.core.voyage.ship.AddOn.STAR_GLASS)).isPresent())
            for (ServerPlayer sp : crew) reveal(sp, star).ifPresent(s -> Notify.news(sp, Notify.Tone.NOTE, "voyage.hop.glass", s.name()));
    }

    // ---- the map ----------------------------------------------------------------------------------------------

    /** The stars this pilot's team knows, for {@link Jumps#chart}. The rest of the galaxy is never sent. */
    static CompoundTag chart(ServerPlayer p) {
        Data d = Data.get(p.server);
        return chart(galaxy(p.server), at(p), orbiting(p).isPresent(), known(p), d.first, EmpireRealms.holders(p.server), d::peopleSeen, Sicknesses.byStar(p.server),
                a -> WorldBreaker.gone(p.server, a).stream().mapToInt(Integer::intValue).sorted().toArray());
    }

    private static CompoundTag chart(Galaxy g, Star at, boolean orbit, Map<Integer, Charting.State> known, Map<Integer, First> firsts, Map<Integer, String> owners,
                                     java.util.function.IntPredicate peoples, Map<Integer, String> sick, java.util.function.IntFunction<int[]> gone) {
        CompoundTag t = new CompoundTag();
        t.putDouble("Radius", g.radius());
        t.putDouble("CoreReach", g.coreSpace().reach());
        t.putDouble("Extent", g.extent());
        t.putInt("At", at.address());
        t.putBoolean("Orbit", orbit);
        String gloam = Empires.core().map(Map.Entry::getKey).orElse("");
        List<StarChart.Row> list = new java.util.ArrayList<>(known.size());
        new TreeMap<>(known).forEach((address, state) -> {
            Star s = g.star(address).orElseThrow();
            String owner = owners.getOrDefault(address, g.gloam(s) ? gloam : "");
            boolean been = state == Charting.State.CHARTED; // a star only seen keeps its name and its planets to itself
            dev.primordia.core.galaxy.StarSystem system = been ? dev.primordia.core.galaxy.StarSystem.of(s) : null;
            First f = been ? firsts.get(address) : null;
            list.add(new StarChart.Row(address, s.x(), s.y(), s.kind(), s.role().id, been ? s.name() : "", owner, been ? s.link() : -1,
                    been ? system.packWorlds() : new int[0], been ? system.packGiants() : new int[0], f == null ? "" : f.player(), f == null ? 0 : f.day(),
                    been && peoples.test(address), been ? sick.getOrDefault(address, "") : "", been ? gone.apply(address) : new int[0]));
        });
        t.putByteArray("Stars", StarChart.write(list));
        return t;
    }

    // ---- /primordia space galaxy ------------------------------------------------------------------------------

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("space").then(Commands.literal("galaxy")
                        .then(Commands.literal("info").executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Galaxy g = galaxy(p.server);
                            Star at = at(p);
                            int drive = Jumps.drive(p);
                            long seen = known(p).values().stream().filter(s -> s == Charting.State.SEEN).count();
                            return Voids.ok(c.getSource(), g.size() + " stars, " + Math.round(g.extent()) + " out to the edge. You are at " + at.name() + " (star "
                                    + at.address() + (orbiting(p).isPresent() ? ", in orbit" : "") + "). Your team has charted " + Data.get(p.server).charted(team(p)).size()
                                    + " and sees " + seen + " more. Drive level " + drive + " hops " + Jumps.reach(p) + ".");
                        }))
                        .then(Commands.literal("reveal").executes(c -> reveal(c.getSource().getPlayerOrException(), 60))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 1000))
                                        .executes(c -> reveal(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "radius"))))))));
    }

    private static int reveal(ServerPlayer p, int radius) {
        Star at = at(p);
        int n = 0;
        for (Star s : galaxy(p.server).stars()) if (s.distance(at) <= radius && Data.get(p.server).chart(team(p), s.address())) n++;
        return Voids.ok(p.createCommandSourceStack(), "Charted " + n + " more stars within " + radius + " of " + at.name());
    }

    // ---- for development screenshots (DevShots), with no world open ---------------------------------------------

    /** Loads the mod's own planets and empires, which a world would have brought. */
    public static void devContent() {
        Planets.REGISTRY.load(devRead("planets", Planets.CODEC, "hush", "selke", "the_end", "scald", "brumal", "verdance", "loft", "fallow", "kiln"));
        dev.primordia.core.voyage.Temperament.REGISTRY.load(devRead("temperaments", EmpireRealms.TEMPERAMENT, "builder", "devout", "envoy", "hoarder", "minstrel", "scholar", "trader", "warden", "warlike")
                .entrySet().stream().collect(java.util.stream.Collectors.toMap(e -> e.getKey().substring(10), Map.Entry::getValue)));
        Empires.REGISTRY.load(devRead("empires", Empires.CODEC, "gloam", "korrund", "lumen", "tessellate", "vashti"));
        // Every part too, so a generated empire's people can be made.
        try (var files = java.nio.file.Files.list(net.neoforged.fml.ModList.get().getModFileById(dev.primordia.neoforge.Primordia.MODID).getFile().findResource("data", "primordia", "parts"))) {
            String[] names = files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json")).map(f -> f.substring(0, f.length() - 5)).toArray(String[]::new);
            dev.primordia.neoforge.data.PartDataLoader.INSTANCE.accept(devRead("parts", dev.primordia.neoforge.data.GenomeCodecs.PART_JSON, names), java.util.List.of());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static <T> Map<String, T> devRead(String folder, com.mojang.serialization.Codec<T> codec, String... names) {
        Map<String, T> out = new LinkedHashMap<>();
        for (String n : names) {
            try (var in = new java.io.InputStreamReader(java.util.Objects.requireNonNull(
                    Galaxies.class.getResourceAsStream("/data/primordia/" + folder + "/" + n + ".json")), java.nio.charset.StandardCharsets.UTF_8)) {
                out.put("primordia:" + n, codec.parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseReader(in)).getOrThrow());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return out;
    }

    static Galaxy devGalaxy() {
        return Galaxy.reaching(42, Galaxy.DEFAULT_SIZE, 0, Galaxy.SPORE);
    }

    /** The star {@link #devChart} has its ship in orbit of. */
    public static int devLast() {
        return devChart(true).getCompound("Galaxy").getInt("At");
    }

    /** A made-up team's map: a level 3 drive and a dozen stars charted, on the ground at home or in orbit further out. */
    public static CompoundTag devChart(boolean orbit) {
        Galaxy g = devGalaxy();
        Set<Integer> charted = new TreeSet<>(Set.of(2, 3));
        Star last = g.role(Star.Role.NEAR);
        Map<Integer, First> firsts = new TreeMap<>(Map.of(2, new First("Alex", 41), 3, new First("Steve", 44)));
        for (int i = 0; i < 12; i++) {
            Star from = last;
            Optional<Star> next = g.stars().stream().filter(s -> s.role() == Star.Role.NONE && !charted.contains(s.address()) && from.distance(s) <= DriveRange.of(3)
                    && (!s.planets().isEmpty() || s.kind() == Star.Kind.BLACK_HOLE)).min(java.util.Comparator.comparingDouble(s -> from.distance(s) + s.distance(g.centre()) * 0.3));
            if (next.isEmpty()) break;
            last = next.get();
            charted.add(last.address());
            firsts.put(last.address(), new First(i % 3 == 0 ? "Alex" : "Steve", 45 + i));
        }
        CompoundTag t = new CompoundTag();
        t.putInt("Fuel", 2);
        t.putInt("Tank", 3);
        t.putInt("Drive", 3);
        t.putInt("Reach", (int) DriveRange.of(3));
        t.putString("Design", dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).encode());
        t.putString("Here", PlanetRules.HOME);
        CompoundTag cover = new CompoundTag();
        for (var e : Planets.all().entrySet()) cover.putDouble(e.getKey(), e.getValue().hazards().size() > 1 ? 0.5 : 1);
        t.put("Cover", cover);
        CompoundTag posts = new CompoundTag(), empires = new CompoundTag();
        Empires.all().forEach((id, e) -> e.posts().forEach(planet -> posts.putString(planet, id)));
        empires.put("Posts", posts);
        Map<String, dev.primordia.core.voyage.Empire> all = new LinkedHashMap<>(Empires.all());
        Map<Integer, String> land = EmpireRealms.devLand(g, 42, all);
        if (orbit) land.putIfAbsent(last.address(), all.keySet().stream().filter(id -> id.startsWith(dev.primordia.core.galaxy.EmpireGen.ID)).findFirst().orElseThrow()); // someone to hail
        java.util.UUID town = new java.util.UUID(3, 9);
        for (int a : charted) if (g.role(Star.Role.NEAR).distance(g.star(a).orElseThrow()) < 30 && !land.containsKey(a)) land.put(a, dev.primordia.core.galaxy.EmpireLand.TOWN + town);
        Map<Integer, Charting.State> known = Charting.known(g, charted, Charting.sight(3));
        CompoundTag met = new CompoundTag(), teams = new CompoundTag();
        all.forEach((id, e) -> {
            if (!Empires.all().containsKey(id) && land.entrySet().stream().noneMatch(x -> x.getValue().equals(id) && known.containsKey(x.getKey()))) return;
            CompoundTag one = EmpireRealms.describe(e, dev.primordia.core.galaxy.EmpireLand.of(land, id).size());
            one.putBoolean("Met", e.angle() != 0 || e.core());
            one.putInt("Meter", e.core() ? -100 : e.temperament().start() * 3);
            one.putString("Stance", e.core() ? "WAR" : e.trait().equals("trader") ? "ALLIED" : "NEUTRAL");
            dev.primordia.core.galaxy.EmpireLand.of(land, id).stream().filter(known::containsKey).findFirst().ifPresent(home -> dev.primordia.core.voyage.headquarters.HqKind.of(e.trait()).ifPresent(k -> {
                one.putInt("Home", home);
                one.putString("Hq", k.form.name().toLowerCase(java.util.Locale.ROOT));
            }));
            met.put(id, one);
        });
        teams.put(dev.primordia.core.galaxy.EmpireLand.TOWN + town, EmpireRealms.team("Saltmere", town, dev.primordia.core.galaxy.EmpireLand.of(land, dev.primordia.core.galaxy.EmpireLand.TOWN + town).size()));
        empires.put("Empires", met);
        empires.put("Teams", teams);
        net.minecraft.nbt.ListTag news = new net.minecraft.nbt.ListTag();
        String[][] told = {{"WAR", "the Korrund Ascendancy", "the Vashti Exchange", ""}, {"STAR_SETTLED", "the Lumen Choir", "", last.name()}, {"STAR_TAKEN", "the Quoolan Dominion", "the Zemere Carnival", ""}};
        for (String[] n : told) {
            CompoundTag one = Empires.writeEvent(new dev.primordia.core.voyage.EmpirePolitics.Event(dev.primordia.core.voyage.EmpirePolitics.Kind.valueOf(n[0]), "primordia:korrund", "primordia:vashti", "", 12));
            one.putString("NameA", n[1]);
            one.putString("NameB", n[2]);
            one.putString("Where", n[3]);
            news.add(one);
        }
        empires.put("News", news);
        t.put("Empires", empires);
        CompoundTag nation = new CompoundTag(), worlds = new CompoundTag();
        int[] own = land.entrySet().stream().filter(e -> e.getValue().endsWith(town.toString())).mapToInt(Map.Entry::getKey).toArray();
        nation.putInt("Need", dev.primordia.core.voyage.Beats.STARS);
        nation.putString("Town", dev.primordia.core.galaxy.EmpireLand.TOWN + town);
        nation.putIntArray("Counts", java.util.Arrays.stream(own).limit(3).toArray());
        for (int a : own) worlds.putString("" + a, a % 2 == 0 ? "settled" : "sheltered");
        nation.put("Worlds", worlds);
        if (own.length > 1) nation.putIntArray("Routes", new int[]{own[0], own[own.length - 1]});
        charted.stream().filter(a -> land.getOrDefault(a, "").startsWith("primordia:")).findFirst().flatMap(g::star).ifPresent(s -> {
            CompoundTag best = new CompoundTag();
            best.putInt("Star", s.address());
            best.putString("Name", s.name());
            best.putString("Spice", dev.primordia.core.voyage.Spice.EMBERPEPPER.id);
            best.putInt("Pays", 320);
            best.putBoolean("Held", true);
            nation.put("Best", best);
        });
        t.put("Nation", nation);
        t.put("Crossing", CrossingBoard.dev(g, orbit ? last : g.home()));
        CompoundTag scan = new CompoundTag();
        for (var r : dev.primordia.core.galaxy.StarPlanets.roll(g, last)) {
            CompoundTag read = Landings.read(r, 0.4);
            read.putLong("Seed", dev.primordia.core.galaxy.StarSystem.ball(last, r.id().index()));
            scan.put(r.id().dimension(), read);
        }
        CompoundTag pins = new CompoundTag();
        var kinds = dev.primordia.core.galaxy.GlobePin.Kind.class;
        pins.putIntArray(PlanetRules.HOME, dev.primordia.core.galaxy.GlobePin.pack(List.of(new dev.primordia.core.galaxy.GlobePin(Enum.valueOf(kinds, "PAD"), 0.3, 0), new dev.primordia.core.galaxy.GlobePin(Enum.valueOf(kinds, "TOWN"), 0.33, 0.05))));
        t.put("Pins", pins);
        t.put("Scan", scan);
        t.put("Galaxy", chart(g, orbit ? last : g.home(), orbit, known, firsts, land, a -> false, Map.of(), a -> new int[0]));
        ListTag crew = new ListTag(), alarms = new ListTag();
        for (int a : new int[]{2, last.address()}) {
            CompoundTag one = new CompoundTag();
            one.putString("Name", a == 2 ? "Alex" : "Steve");
            one.putInt("Star", a);
            crew.add(one);
        }
        CompoundTag alarm = new CompoundTag();
        alarm.putInt("Star", 3);
        alarm.putString("Name", "Hush");
        alarm.putInt("Left", 400);
        alarms.add(alarm);
        t.put("Crew", crew);
        t.put("Alarms", alarms);
        return t;
    }

    /** The same made-up map for a town that lit the Kiln: two of the Gloam's worlds are awake and it has charges for the rest. */
    public static CompoundTag devKindled() {
        CompoundTag t = devChart(true), crossing = t.getCompound("Crossing");
        Galaxy g = devGalaxy();
        ListTag woken = new ListTag();
        g.stars().stream().filter(s -> g.gloam(s) && !dev.primordia.core.galaxy.StarPlanets.roll(g, s).isEmpty()).limit(2).forEach(s -> {
            CompoundTag one = new CompoundTag();
            one.putString("Planet", dev.primordia.core.galaxy.StarPlanets.id(s.address(), 0).dimension());
            one.putString("Name", dev.primordia.core.galaxy.StarPlanets.name(s, 0));
            one.putInt("Star", s.address());
            woken.add(one);
        });
        crossing.put("Woken", woken);
        crossing.putInt("Left", 3);
        return t;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The nearest star to where this player is that isn't in the Home Cluster and has planets nobody can land on yet. */
    public static Star forTestsEmptyStar(ServerPlayer p) {
        Star at = at(p);
        return galaxy(p.server).stars().stream().filter(s -> s.role() == Star.Role.NONE && !s.planets().isEmpty())
                .min(java.util.Comparator.comparingDouble(at::distance)).orElseThrow();
    }

    /** Puts a pilot in orbit of a star, as a hop there would, while they stay in the ship they fly now. */
    public static void forTestsOrbit(ServerPlayer p, int star) {
        orbits.get().put(p.getUUID(), new Orbit(Jumps.piloting(p).orElseThrow().getUUID(), star));
    }

    public static Star forTestsAt(ServerPlayer p) {
        return at(p);
    }

    public static CompoundTag forTestsChart(ServerPlayer p) {
        return chart(p);
    }

    /** The stars on this player's map, by address. */
    public static Map<Integer, StarChart.Row> forTestsStars(ServerPlayer p) {
        Map<Integer, StarChart.Row> out = new TreeMap<>();
        for (StarChart.Row r : StarChart.read(chart(p).getByteArray("Stars"))) out.put(r.address(), r);
        return out;
    }

    /**
     * The nearest star to home that this player's team hasn't charted, charted for them with no credit or pay (the
     * Ender Dragon's reward, second vanilla audit, finding 16). Empty if every star is charted.
     */
    public static Optional<Star> revealNearest(ServerPlayer p) {
        return reveal(p, galaxy(p.server).home());
    }

    /** The same, nearest to any star. */
    private static Optional<Star> reveal(ServerPlayer p, Star from) {
        Galaxy g = galaxy(p.server);
        Set<Integer> charted = Data.get(p.server).charted(team(p));
        Optional<Star> next = g.stars().stream().filter(s -> s.role() != Star.Role.HOME && !charted.contains(s.address()))
                .min(java.util.Comparator.comparingDouble(from::distance));
        next.ifPresent(s -> Data.get(p.server).chart(team(p), s.address()));
        return next;
    }

    /** Charts a star for a player's team, with no credit or pay, as {@code galaxy reveal} does. */
    public static void forTestsReveal(ServerPlayer p, int star) {
        Data.get(p.server).chart(team(p), star);
    }

    /** Drops what tests charted for these teams and players, and the credit for a star. */
    public static void forTestsForget(MinecraftServer server, Collection<UUID> ids, int star) {
        Data d = Data.get(server);
        for (UUID id : ids) {
            d.charted.remove(id);
            d.paid.remove(id);
            orbits.get().remove(id);
        }
        d.first.remove(star);
        d.setDirty();
    }

    // ---- saved state ------------------------------------------------------------------------------------------

    /** Who charted a star first, by the name they had then, and the day of the world. */
    public record First(String player, long day) {}

    /** World data {@code primordia_galaxy}. */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_galaxy";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        /** How many stars this world's galaxy has; 0 until it is first opened. Kept, so addresses never move. */
        private int size;
        /** How many shells of stars it has past those; 0 in files from before there were any. Never fewer than it was. */
        private int reach;
        /** Whether the written empires' names and bodies come from this world's seed; false in worlds from before they did, which keep the ones they had. */
        private boolean empiresVary;
        /** The stars each team charted, by town id (or player id for one with no town). */
        final Map<UUID, Set<Integer>> charted = new LinkedHashMap<>();
        private final Map<Integer, First> first = new TreeMap<>();
        /** The stars each player was paid for in 0.27.0, before badges. Only read now ({@link Deeds#catchUp}). */
        private final Map<UUID, Set<Integer>> paid = new LinkedHashMap<>();
        /** The stars whose people some team has seen, read from orbit: marked on every team's map. None in files from before planets had people. */
        private final Set<Integer> peoples = new TreeSet<>();

        public static Data get(MinecraftServer server) {
            Data d = server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
            if (d.size == 0) d.open(PrimordiaConfig.get(PrimordiaConfig.GALAXY_SIZE), Voyage.Data.get(server).pads.keySet());
            return d;
        }

        /** The first time a world has a galaxy: teams already flying know the Home Cluster from the old chart. */
        void open(int stars, Collection<UUID> flying) {
            size = Math.max(Galaxy.MIN_SIZE, Math.min(Galaxy.MAX_SIZE, stars));
            empiresVary = flying.isEmpty(); // someone flying before there was a galaxy may have met them
            for (UUID team : flying) for (Star.Role r : Star.Role.values()) if (r.cluster()) chart(team, r.ring);
            setDirty();
        }

        public int size() { return size; }

        public boolean empiresVary() { return empiresVary; }

        /** How many shells of the Reach this world has. */
        public int reach() { return reach; }

        void reach(int shells) {
            if (shells <= reach) return;
            reach = shells;
            setDirty();
        }

        public Set<Integer> charted(UUID team) {
            return Set.copyOf(charted.getOrDefault(team, Set.of()));
        }

        public Optional<First> first(int star) {
            return Optional.ofNullable(first.get(star));
        }

        /** Charts a star for a team. Whether it is new to them. */
        public boolean chart(UUID team, int star) {
            boolean added = charted.computeIfAbsent(team, k -> new TreeSet<>()).add(star);
            if (added) setDirty();
            return added;
        }

        void setFirst(int star, First f) {
            first.put(star, f);
            setDirty();
        }

        /** A team has seen a star's people. */
        void sawPeople(int star) {
            if (peoples.add(star)) setDirty();
        }

        public boolean peopleSeen(int star) {
            return peoples.contains(star);
        }

        /** The stars a player charted before badges counted them. */
        Set<Integer> paidBefore(UUID player) {
            return paid.getOrDefault(player, Set.of());
        }

        private static CompoundTag write(Map<UUID, Set<Integer>> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((id, stars) -> t.put(id.toString(), new IntArrayTag(List.copyOf(stars))));
            return t;
        }

        private static void read(CompoundTag t, Map<UUID, Set<Integer>> into) {
            for (String k : t.getAllKeys()) {
                Set<Integer> stars = new TreeSet<>();
                for (int a : t.getIntArray(k)) stars.add(a);
                into.put(UUID.fromString(k), stars);
            }
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            tag.putInt("Size", size);
            if (reach > 0) tag.putInt("Reach", reach);
            if (empiresVary) tag.putBoolean("EmpiresVary", true);
            tag.put("Charted", write(charted));
            tag.put("Paid", write(paid));
            ListTag l = new ListTag();
            first.forEach((star, f) -> {
                CompoundTag e = new CompoundTag();
                e.putInt("Star", star);
                e.putString("Player", f.player());
                e.putLong("Day", f.day());
                l.add(e);
            });
            tag.put("First", l);
            if (!peoples.isEmpty()) tag.put("Peoples", new IntArrayTag(List.copyOf(peoples)));
            return Versioned.stamp(tag, SaveFormats.GALAXY);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.GALAXY);
            Data d = new Data();
            d.size = tag.getInt("Size");
            d.reach = Math.max(0, Math.min(Galaxy.MOST_SHELLS, tag.getInt("Reach"))); // a broken file must not hang the start
            d.empiresVary = tag.getBoolean("EmpiresVary");
            read(tag.getCompound("Charted"), d.charted);
            read(tag.getCompound("Paid"), d.paid);
            for (Tag t : tag.getList("First", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.first.put(e.getInt("Star"), new First(e.getString("Player"), e.getLong("Day")));
            }
            for (int a : tag.getIntArray("Peoples")) d.peoples.add(a);
            return d;
        }

        /** Written out and read back, as a server restart would. */
        public static Data forTestsReload(MinecraftServer server) {
            return load(get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        }

        /** A file with this many shells past the core, written out and read back, and then opened by a world that asks for fewer. */
        public static int forTestsReach(MinecraftServer server, int shells) {
            Data d = new Data();
            d.reach(shells);
            Data back = load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            back.reach(shells - 1);
            return back.reach;
        }

        /** A world from before the galaxy, opened with this team flying already. */
        public static Data forTestsOldWorld(UUID flying) {
            Data d = new Data();
            d.open(Galaxy.DEFAULT_SIZE, List.of(flying));
            return d;
        }
    }
}
