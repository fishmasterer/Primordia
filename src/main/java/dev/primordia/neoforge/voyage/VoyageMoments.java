package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.Town;
import dev.primordia.core.moment.VoyageBeats.Kind;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.CrossBeats.Part;
import dev.primordia.core.moment.GreetBeats.Heard;
import dev.primordia.core.moment.GreetBeats.Stand;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Vents;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Anthems;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.CityMoments;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells players who are there of the space stage's big moments (docs/space-moments.md), as {@link CityMoments} does of a town's. It only
 * looks on: what it tells of is done and saved, and nothing a player does with a scene changes that.
 */
public final class VoyageMoments {
    private VoyageMoments() {}

    /** How near a member has to be to a new colony to see it founded. */
    public static final double NEAR = 96;

    /** What was sent to whom, for tests: memory only. */
    private static final ServerScoped<List<Map.Entry<UUID, VoyageMomentPayload>>> SENT = ServerScoped.of(ArrayList::new); // memory-only: what was sent, for the tests

    /** A player has come down on the first planet of their life. */
    static void landed(ServerPlayer p, String planetId, Planet planet) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        boolean home = planetId.equals(dev.primordia.core.galaxy.SkyBall.HOME_FROM);
        send(p, new VoyageMomentPayload(Kind.LANDING.ordinal(), true, p.blockPosition(), planet.name(), 0, home, t.map(Town::id).orElse(p.getUUID()), ""));
    }

    /** A town has founded a colony. Its founder sees the whole of it the first time, others who are near the ring and the card. */
    static void founded(ServerPlayer founder, Town t, Outpost o, String planet, boolean first) {
        MinecraftServer server = founder.server;
        List<int[]> vents = Climates.vents(server, o.planet());
        boolean vent = Vents.reaches(vents, o.x(), o.z());
        int[] v = vent ? Vents.nearest(vents, o.x(), o.z()) : new int[]{o.x(), o.z()};
        for (ServerPlayer p : there(server, t, o.dim())) {
            boolean own = p.getUUID().equals(founder.getUUID());
            if (!own && o.distanceSq(p.getX(), p.getZ()) > NEAR * NEAR) continue;
            send(p, new VoyageMomentPayload(Kind.COLONY.ordinal(), own && first, at(o), planet, 0, vent, t.id(), tune(server, t), VoyageMomentPayload.there(new BlockPos(v[0], o.y(), v[1]))));
        }
    }

    /** A planet has risen. Each member of a town with a colony there who stands on it is told once, of their nearest colony. */
    static void rose(MinecraftServer server, String planetId, TerraRules.Stage now) {
        Planet planet = Planets.get(planetId).orElse(null);
        if (planet == null) return;
        List<Outpost> all = Climates.colonies(server, planetId);
        for (UUID town : all.stream().map(Outpost::town).distinct().toList()) {
            List<Outpost> ours = all.stream().filter(o -> o.town().equals(town)).toList();
            Town t = Outposts.town(server, ours.get(0)).orElse(null);
            if (t == null) continue;
            boolean living = now == TerraRules.Stage.LIVING;
            boolean first = living && Voyage.Data.get(server).outposts(town).values().stream().noneMatch(o -> !o.planet().equals(planetId) && Climates.stage(server, o.planet()) == TerraRules.Stage.LIVING);
            for (ServerPlayer p : there(server, t, ours.get(0).dim())) {
                Outpost near = ours.stream().min(Comparator.comparingDouble(o -> o.distanceSq(p.getX(), p.getZ()))).orElseThrow();
                send(p, new VoyageMomentPayload(Kind.LIFE.ordinal(), first, at(near), planet.name(), now.ordinal(), planet.hazards().contains("no_air"), town, tune(server, t)));
            }
        }
    }

    // ---- a star ---------------------------------------------------------------------------------------------------

    /** An empire's star is a town's: {@code how} is bought, won or given. */
    static void starWon(MinecraftServer server, UUID town, String empireId, int star, String how) {
        Light way = how.equals("bought") ? Light.TRADE : how.equals("won") ? Light.FORCE : Light.INFLUENCE;
        CompoundTag extra = new CompoundTag();
        Empires.get(empireId).ifPresent(e -> {
            var yard = EmpireYards.offers(server, empireId, e);
            extra.putString("Theirs", yard.get(way == Light.TRADE ? 0 : yard.size() - 1).encode());
        });
        put(extra, "People", Optional.of(EmpireRealms.body(server.overworld(), empireId)));
        star(server, town, star, way, empireId, extra);
    }

    /** A planet's people have brought a town their star. */
    static void starJoined(MinecraftServer server, UUID town, String planet, int star) {
        CompoundTag extra = new CompoundTag();
        for (ServerLevel l : server.getAllLevels()) if (l instanceof PlanetLevel at && Voyage.dim(l).equals(planet)) put(extra, "People", PeopleMembers.body(at));
        star(server, town, star, Light.INFLUENCE, "", extra);
    }

    /** An empire is won at its headquarters: {@code by} signed there or stood in its leader's hall, or was one of those who did. */
    static void homeWon(MinecraftServer server, UUID town, HqFights.Field at, Light way, ServerPlayer by) {
        CompoundTag extra = new CompoundTag(), home = new CompoundTag();
        Empire e = Empires.get(at.empire()).orElse(null);
        if (e == null) return;
        var yard = EmpireYards.offers(server, at.empire(), e);
        if (!yard.isEmpty()) extra.putString("Theirs", yard.get(way == Light.TRADE ? 0 : yard.size() - 1).encode());
        put(extra, "People", Optional.of(EmpireRealms.body(server.overworld(), at.empire())));
        BlockPos o = at.at();
        var seat = dev.primordia.core.moment.HomeBeats.seat(at.plan(), o.getX(), o.getY(), o.getZ());
        var whole = dev.primordia.core.moment.HomeBeats.whole(at.plan(), o.getX(), o.getY(), o.getZ());
        ListTag seats = new ListTag(), wholes = new ListTag();
        for (double d : new double[]{seat.x(), seat.y(), seat.z(), seat.yaw(), seat.box()[0], seat.box()[1], seat.box()[2], seat.box()[3], seat.box()[4], seat.box()[5]}) seats.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        for (double d : new double[]{whole.x(), whole.y(), whole.z(), whole.half(), whole.side()}) wholes.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        home.put("Seat", seats);
        home.put("Whole", wholes);
        home.putLongArray("Guns", dev.primordia.core.moment.HomeBeats.guns(at.plan()).stream().map(at::in).mapToLong(v -> BlockPos.containing(v).asLong()).toArray());
        home.putBoolean("Station", !at.city());
        home.putString("Was", dev.primordia.core.civ.CityKit.nearestColour(e.colour()));
        extra.put("Home", home);
        home(server, town, at, way, by, extra, new net.minecraft.world.phys.Vec3(seat.x(), seat.y(), seat.z()), e.name());
    }

    /** An empire gives up these stars of its own accord: one card for all of them. */
    static void ceded(MinecraftServer server, UUID town, String empireId, List<Integer> stars) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null || stars.isEmpty()) return;
        CompoundTag extra = new CompoundTag();
        extra.putString("Of", Empires.get(empireId).map(Empire::name).orElse("?"));
        extra.putInt("Stars", stars.size());
        String name = Galaxies.galaxy(server).star(stars.get(0)).map(Star::name).orElse("?");
        for (ServerPlayer p : EmpireHails.online(server, town))
            send(p, new VoyageMomentPayload(Kind.CEDED.ordinal(), false, p.blockPosition(), name, Light.FORCE.ordinal(), false, town, "", extra));
    }

    /**
     * Everyone of the town who is on is told. Who is in space may see it from above the star, and who is where it was decided sees that first:
     * on a world of that star, or for one that was bought, of any star of whoever sold it.
     */
    private static void star(MinecraftServer server, UUID town, int address, Light way, String empireId, CompoundTag extra) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        Star star = Galaxies.galaxy(server).star(address).orElse(null);
        if (t == null || star == null) return;
        List<ServerPlayer> on = online(server, town);
        if (on.isEmpty()) return;
        system(server, t, star, extra);
        String tune = tune(server, t);
        for (ServerPlayer p : on) {
            // They stand in front, and the others who are there behind them.
            CompoundTag own = own(p, star, extra, java.util.stream.Stream.concat(java.util.stream.Stream.of(p), on.stream().filter(q -> q != p && q.level() == p.level() && q.distanceTo(p) < NEAR)));
            boolean space = Galaxies.orbiting(p).isPresent();
            Optional<Star> under = space ? Optional.empty() : Landings.star(server, Voyage.dim(p.serverLevel()));
            boolean there = shots || under.filter(s -> s.address() == address || way == Light.TRADE && EmpireRealms.empireAt(server, s.address()).filter(empireId::equals).isPresent()).isPresent();
            send(p, new VoyageMomentPayload(Kind.STAR.ordinal(), there, p.blockPosition(), star.name(), way.ordinal(), space || there, town, tune, own));
        }
    }

    /** Whoever is at the headquarters sees all of it, who is elsewhere in space sees it from above the star on, and the town's others its card. */
    private static void home(MinecraftServer server, UUID town, HqFights.Field at, Light way, ServerPlayer by, CompoundTag extra, net.minecraft.world.phys.Vec3 seat, String empire) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        Star star = Galaxies.galaxy(server).star(at.star()).orElse(null);
        List<ServerPlayer> on = online(server, town);
        if (t == null || star == null || on.isEmpty()) return;
        system(server, t, star, extra);
        String tune = tune(server, t);
        for (ServerPlayer p : on) {
            boolean same = p.level() == at.level() && (at.city() || Deep.systemOf(p).filter(s -> s.address() == at.star()).isPresent());
            boolean there = same && (p.position().distanceTo(seat) <= NEAR || at.out(p.position()) <= NEAR && p.getRootVehicle() instanceof ShipEntity);
            CompoundTag own = own(p, star, extra, java.util.stream.Stream.concat(java.util.stream.Stream.of(by), on.stream().filter(q -> q != by && q.level() == at.level() && q.position().distanceTo(seat) < NEAR)));
            own.getCompound("Home").putBoolean("Same", same);
            send(p, new VoyageMomentPayload(Kind.HOME.ordinal(), there, same ? BlockPos.containing(seat) : p.blockPosition(), empire, way.ordinal(), there || Galaxies.orbiting(p).isPresent(), town, tune, own));
        }
    }

    private static List<ServerPlayer> online(MinecraftServer server, UUID town) { return EmpireHails.online(server, town).stream().filter(p -> p.isAlive() && !p.isSpectator()).toList(); }

    /** What everybody is told of a star and the town that has won it. */
    private static void system(MinecraftServer server, Town t, Star star, CompoundTag extra) {
        StarSystem system = StarSystem.of(star);
        extra.putInt("Kind", star.kind().ordinal());
        extra.putLong("Seed", SystemLayout.seed(star));
        extra.putIntArray("Worlds", system.packWorlds());
        extra.putIntArray("Giants", system.packGiants());
        extra.putIntArray("Gone", WorldBreaker.gone(server, star.address()).stream().mapToInt(Integer::intValue).toArray());
        extra.putString("Dye", PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS) ? TownLooks.now(server, t).colour() : "cyan");
    }

    /** That, with what one player knows of the star, their ship, and those who stand in the picture. */
    private static CompoundTag own(ServerPlayer p, Star star, CompoundTag extra, java.util.stream.Stream<ServerPlayer> shown) {
        CompoundTag own = extra.copy();
        // Worlds its own team hasn't charted are told of as the map tells of them: that they are there.
        if (Galaxies.known(p).get(star.address()) == Charting.State.CHARTED) own.put("Balls", Landings.balls(p.server, star));
        Voyage.flown(p).ifPresent(s -> own.putString("Ours", s.design().encode()));
        ListTag heroes = new ListTag();
        shown.map(Forms::genome).flatMap(Optional::stream).limit(4).forEach(g -> tag(g).ifPresent(heroes::add));
        own.put("Heroes", heroes);
        return own;
    }

    /** An empire meets a town and has heard how it won Civilization: its ships come to see whoever spoke to it, and those with them. */
    static void greets(ServerPlayer by, UUID town, String empireId, Empire e, String won) {
        Heard heard = switch (won) {
            case EmpireDeeds.WON_FORCE -> Heard.FORCE;
            case EmpireDeeds.WON_INFLUENCE -> Heard.INFLUENCE;
            case EmpireDeeds.WON_TRADE -> Heard.TRADE;
            default -> Heard.UNION;
        };
        Stand stand = Stand.of(Standing.row(won, e).worth(1));
        CompoundTag extra = new CompoundTag();
        extra.putInt("Stand", stand.ordinal());
        var yard = EmpireYards.offers(by.server, empireId, e);
        extra.putString("Theirs", yard.get(stand == Stand.FULL && heard == Heard.TRADE ? 0 : yard.size() - 1).encode());
        String tune = TownSavedData.get(by.server).get(town).map(t -> tune(by.server, t)).orElse("");
        for (ServerPlayer p : EmpireHails.online(by.server, town)) if (p == by || p.level() == by.level() && p.distanceTo(by) < NEAR)
            send(p, new VoyageMomentPayload(Kind.GREET.ordinal(), false, p.blockPosition(), e.name(), heard.ordinal(), Deep.is(p.level()), town, tune, extra));
    }

    // ---- the way to the Kiln ----------------------------------------------------------------------------------------

    /** A pilot's drive charges for a hop out of open space into the Gloam's: the allies who go too come up beside them, or turn back at peace. */
    public static void setsOut(ServerPlayer pilot, ShipEntity ship, Star from, Star to) {
        UUID town = Voyage.town(pilot).map(Town::id).orElse(null);
        var galaxy = Galaxies.galaxy(pilot.server);
        if (town == null || galaxy.gloam(from) || !galaxy.gloam(to)) return;
        boolean peace = GloamPeace.at(pilot.server, town);
        List<String> who = peace ? GloamPeace.willing(pilot.server, town) : GloamPeace.fleet(pilot.server, town).stream().filter(id -> !EmpireShips.flies(pilot, id)).toList();
        ListTag ships = new ListTag();
        for (String id : who.subList(0, Math.min(dev.primordia.core.voyage.fight.StopRules.ALLIES, who.size())))
            Empires.get(id).map(e -> EmpireYards.offers(pilot.server, id, e)).filter(y -> !y.isEmpty()).ifPresent(y -> ships.add(net.minecraft.nbt.StringTag.valueOf(y.get(0).encode())));
        if (!ships.isEmpty()) crossing(aboard(ship), town, peace ? Part.BACK : Part.FLEET, ships);
    }

    /** A ship came out of a hop at a star of the Gloam's. At peace their ships stand on both sides and let it by. */
    public static void comesIn(ServerPlayer pilot, ShipEntity ship, Star at) {
        UUID town = Voyage.town(pilot).map(Town::id).orElse(null);
        if (town == null || !Galaxies.galaxy(pilot.server).gloam(at) || !GloamPeace.at(pilot.server, town)) return;
        ListTag ships = new ListTag();
        for (int i = 0; i < 3; i++) ships.add(net.minecraft.nbt.StringTag.valueOf(dev.primordia.core.voyage.ship.Yards.gloam(new java.util.Random(at.address() * 31L + i)).encode()));
        crossing(aboard(ship), town, Part.LANE, ships);
    }

    /** Somebody of a town fired on the Gloam, at peace: every eye that looks on goes bright. */
    static void broken(MinecraftServer server, UUID town) {
        crossing(EmpireHails.online(server, town).stream().filter(p -> Deep.is(p.level())).toList(), town, Part.BROKEN, new ListTag());
    }

    private static List<ServerPlayer> aboard(ShipEntity ship) { return ship.getPassengers().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList(); }

    private static void crossing(List<ServerPlayer> who, UUID town, Part part, ListTag ships) {
        CompoundTag extra = new CompoundTag();
        extra.put("Ships", ships);
        for (ServerPlayer p : who) send(p, new VoyageMomentPayload(Kind.CROSSING.ordinal(), false, p.blockPosition(), "", part.ordinal(), true, town, "", extra));
    }

    /** Stars of a player's map that the galaxy from above is sent with at most, and ships of each side. */
    private static final int STARS = 260;

    /**
     * A town has lit the Kiln, or a player with none. Who is at the hearth sees it; the town's others, and the first time ever everyone, see a star
     * flare in their sky with the line they are told.
     *
     * @param burnt whether its fires burnt before, for another town
     */
    static void kilnLit(ServerPlayer by, BlockPos hearth, boolean burnt, boolean everyone) {
        MinecraftServer server = by.server;
        Optional<Town> town = Voyage.town(by);
        java.util.Set<UUID> ours = town.map(t -> java.util.Set.copyOf(RivalCities.members(server, t))).orElse(java.util.Set.of(by.getUUID()));
        List<ServerPlayer> there = server.getPlayerList().getPlayers().stream().filter(p -> p == by || ours.contains(p.getUUID()) && p.isAlive() && !p.isSpectator() && p.level() == by.level() && p.distanceTo(by) < NEAR)
                .sorted(Comparator.comparing(p -> p != by)).toList();
        CompoundTag extra = new CompoundTag();
        var galaxy = Galaxies.galaxy(server).core();
        extra.putDouble("Radius", galaxy.radius());
        extra.putDouble("Extent", Galaxies.galaxy(server).extent());
        extra.putIntArray("Trip", packed(CrossingBoard.came(by)));
        extra.putString("Dye", town.filter(t -> PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS)).map(t -> TownLooks.now(server, t).colour()).orElse("cyan"));
        ListTag allies = new ListTag(), ships = new ListTag(), gloam = new ListTag();
        there.stream().flatMap(p -> EmpireShips.lent(p).stream()).distinct().limit(dev.primordia.core.moment.KilnBeats.ALLIES.size()).forEach(id -> {
            tag(EmpireRealms.body(server.overworld(), id)).ifPresent(allies::add);
            if (ships.size() < dev.primordia.core.moment.KilnBeats.SHIPS.length) flagship(server, id).ifPresent(ships::add);
        });
        // Where there is peace the Gloam look on from far off.
        if (Kiln.peace(by)) Empires.core().flatMap(e -> flagship(server, e.getKey())).ifPresent(gloam::add);
        extra.put("Allies", allies);
        extra.put("Ships", ships);
        extra.put("Gloam", gloam);
        String name = town.map(Town::name).orElse(by.getName().getString()), tune = town.map(t -> tune(server, t)).orElse("");
        UUID id = town.map(Town::id).orElse(by.getUUID());
        for (ServerPlayer p : there) {
            CompoundTag own = extra.copy();
            List<Star> known = Galaxies.known(p).keySet().stream().sorted().flatMap(a -> galaxy.star(a).stream()).toList();
            int step = Math.max(1, (known.size() + STARS - 1) / STARS);
            own.putIntArray("Stars", packed(java.util.stream.IntStream.range(0, known.size()).filter(i -> i % step == 0).mapToObj(known::get).toList()));
            // Whoever lit it has their hand on the hearth, whoever watches.
            ListTag heroes = new ListTag();
            there.stream().map(Forms::genome).flatMap(Optional::stream).limit(4).forEach(g -> tag(g).ifPresent(heroes::add));
            own.put("Heroes", heroes);
            own.putFloat("Side", (float) Math.toDegrees(Math.atan2(by.getX() - hearth.getX() - 0.5, by.getZ() - hearth.getZ() - 0.5)));
            send(p, new VoyageMomentPayload(Kind.KILN.ordinal(), true, hearth, name, burnt ? 1 : 0, true, id, tune, own));
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (!there.contains(p) && (everyone || ours.contains(p.getUUID()))) send(p, new VoyageMomentPayload(Kind.KILN.ordinal(), false, p.blockPosition(), name, 0, false, id, ""));
    }

    /**
     * The Kindling has woken one of the Gloam's worlds. Those of the team by the ship see it: a row of lights that grows, and at the fifth, which
     * ends the stage, all of it.
     *
     * @param worlds the worlds the team has woken, in order, this one the last
     */
    static void woken(ServerPlayer by, UUID team, List<String> worlds, List<ServerPlayer> there) {
        if (worlds.isEmpty() || worlds.size() > dev.primordia.core.voyage.Kindling.WAKE) return;
        MinecraftServer server = by.server;
        String id = worlds.get(worlds.size() - 1);
        boolean last = worlds.size() == dev.primordia.core.voyage.Kindling.WAKE;
        CompoundTag extra = new CompoundTag();
        extra.put("Ball", Landings.ball(server, id));
        ListTag row = new ListTag();
        for (String w : worlds.subList(0, worlds.size() - 1)) row.add(Landings.ball(server, w));
        extra.put("Row", row);
        Sicknesses.star(server, id).ifPresent(s -> {
            extra.putInt("Kind", s.kind().ordinal());
            extra.putLong("Seed", SystemLayout.seed(s));
        });
        Voyage.flown(by).ifPresent(s -> extra.putString("Ours", s.design().encode()));
        for (ServerPlayer p : there)
            send(p, new VoyageMomentPayload(Kind.WOKEN.ordinal(), last, p.blockPosition(), last ? teamName(p) : Climates.name(id), worlds.size(), true, team, last ? tune(p) : "", extra));
    }

    /** A player whose town has its five worlds, and who wasn't there for the last: only its card. */
    static void fiveWoken(ServerPlayer p, UUID team) {
        send(p, new VoyageMomentPayload(Kind.WOKEN.ordinal(), true, p.blockPosition(), teamName(p), dev.primordia.core.voyage.Kindling.WAKE, false, team, tune(p)));
    }

    /** What a Gloam raid at a colony does now, to whoever is there for it. {@code extra} is as {@link VoyageMomentPayload} says. */
    static void raid(ServerPlayer p, Outpost o, dev.primordia.core.moment.RaidBeats.Phase phase, CompoundTag extra) {
        send(p, new VoyageMomentPayload(Kind.RAID.ordinal(), false, at(o), Climates.name(o.planet()), phase.ordinal(), false, o.town(), "", extra));
    }

    private static String teamName(ServerPlayer p) { return Voyage.town(p).map(Town::name).orElse(p.getName().getString()); }

    private static String tune(ServerPlayer p) { return Voyage.town(p).map(t -> tune(p.server, t)).orElse(""); }

    private static Optional<Tag> flagship(MinecraftServer server, String empireId) {
        return Empires.get(empireId).map(e -> EmpireYards.offers(server, empireId, e)).filter(y -> !y.isEmpty()).map(y -> net.minecraft.nbt.StringTag.valueOf(y.get(y.size() - 1).encode()));
    }

    /** Places in the galaxy, x and y by turns, in sixteenths. */
    private static int[] packed(List<Star> stars) { return stars.stream().flatMapToInt(s -> java.util.stream.IntStream.of((int) Math.round(s.x() * 16), (int) Math.round(s.y() * 16))).toArray(); }

    /** Development only: the scene of an empire's star, as if it was won where this player is. */
    public static void forShotsStar(ServerPlayer p, Light way) {
        UUID town = Voyage.town(p).map(Town::id).orElseThrow();
        String id = EmpireRealms.realms(p.server).keySet().iterator().next();
        shots = true;
        starWon(p.server, town, id, EmpireRealms.realms(p.server).get(id).home(), way == Light.TRADE ? "bought" : way == Light.FORCE ? "won" : "given");
        shots = false;
    }

    /** Development only: the scene of an empire won at the headquarters this player is in or by. */
    public static void forShotsHome(ServerPlayer p, Light way) {
        dev.primordia.neoforge.voyage.headquarters.HqVisits.here(p).flatMap(h -> HqFights.field(p.server, h.star())).ifPresent(at -> homeWon(p.server, Voyage.town(p).map(Town::id).orElseThrow(), at, way, p));
    }

    /** Development only: the forge where this player stands, and its lighting. */
    public static void forShotsKiln(ServerPlayer p, boolean burnt) {
        BlockPos at = p.blockPosition().offset(0, 1, -3);
        PlanetLife.buildForge(p.serverLevel(), at, true);
        kilnLit(p, at, burnt, false);
    }

    /** Development only: the waking of this many of the Gloam's worlds, as if the last were done from this player's ship. */
    public static void forShotsWoken(ServerPlayer p, int n) {
        var galaxy = Galaxies.galaxy(p.server);
        List<String> ids = galaxy.stars().stream().filter(s -> galaxy.gloam(s) && s != galaxy.centre()).limit(n).map(s -> dev.primordia.core.galaxy.StarPlanets.id(s.address(), 0).dimension()).toList();
        woken(p, Voyage.town(p).map(Town::id).orElse(p.getUUID()), ids, List.of(p));
    }

    /** Development only: a Gloam raid where this player stands: it comes, a thief pulls from there, or it falls. */
    public static void forShotsRaid(ServerPlayer p, BlockPos at, dev.primordia.core.moment.RaidBeats.Phase phase) {
        Outpost o = Outpost.found(p.getUUID(), "primordia:hush", "primordia:hush", at.getX(), at.getY(), at.getZ(), 0);
        CompoundTag extra = new CompoundTag();
        var ships = p.serverLevel().getEntitiesOfClass(Voids.CorsairEntity.class, new net.minecraft.world.phys.AABB(at).inflate(NEAR));
        if (phase == dev.primordia.core.moment.RaidBeats.Phase.COMES) {
            Voids.CorsairEntity c = Voids.CORSAIR.get().create(p.serverLevel());
            c.fly(true, dev.primordia.core.voyage.fight.ShipKind.RAIDER, new java.util.Random(4));
            c.raiding = true;
            c.goal = at.getBottomCenter().add(0, 14, 0);
            c.moveTo(c.goal.x, c.goal.y, c.goal.z, 0, 0);
            p.serverLevel().addFreshEntity(c);
        } else for (Voids.CorsairEntity c : ships) {
            extra.putInt("Ship", c.getId());
            extra.putInt("Crates", dev.primordia.core.moment.RaidBeats.CRATES);
            extra.putString("Theirs", c.design().encode());
            extra.putDouble("X", c.getX());
            extra.putDouble("Y", c.getY());
            extra.putDouble("Z", c.getZ());
            if (phase == dev.primordia.core.moment.RaidBeats.Phase.WON) c.discard();
        }
        raid(p, o, phase, extra);
    }

    /** Development only: the scene of a planet that comes to life, as if it did now. */
    public static void forShotsLife(MinecraftServer server, String planetId) { rose(server, planetId, TerraRules.Stage.LIVING); }

    private static boolean shots;

    private static void put(CompoundTag to, String key, Optional<Genome> g) { g.flatMap(VoyageMoments::tag).ifPresent(t -> to.put(key, t)); }

    private static Optional<Tag> tag(Genome g) { return GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result(); }

    // ---- who is there -------------------------------------------------------------------------------------------

    private static List<ServerPlayer> there(MinecraftServer server, Town t, String dim) {
        return RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                .filter(p -> p != null && p.isAlive() && !p.isSpectator() && Voyage.dim(p.serverLevel()).equals(dim)).toList();
    }

    /** Nothing hurts them while it has their view. */
    private static void send(ServerPlayer p, VoyageMomentPayload m) {
        if (m.takesView()) CityMoments.offer(p, m.what().length);
        SENT.get().add(Map.entry(p.getUUID(), m));
        if (SENT.get().size() > 64) SENT.get().remove(0);
        Net.send(p, m);
    }

    private static BlockPos at(Outpost o) { return new BlockPos(o.x(), o.y(), o.z()); }

    private static String tune(MinecraftServer server, Town t) { return Anthems.on() ? Anthems.of(server, t.id()).map(Anthem::encode).orElse("") : ""; }

    public static List<VoyageMomentPayload> forTestsSent(ServerPlayer p) {
        return SENT.get().stream().filter(e -> e.getKey().equals(p.getUUID())).map(Map.Entry::getValue).toList();
    }
}
