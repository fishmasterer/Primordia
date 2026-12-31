package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Ledger;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Spice;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Chart room's Ledger and Job slate on the server ({@link Ledger}). A line is written when a player opens a post's
 * screen at the post, or a colony's at the colony, and at no other time; it is read only at a Chart table, where the
 * Job slate also lists the jobs the towns of everyone aboard hold. Nothing here buys, sells, collects or sets a route.
 */
public final class Ledgers {
    private Ledgers() {}

    /** The most lines the Job slate sends, however many towns are aboard. */
    static final int SLATE_ROWS = 64;

    public static Ledger of(ServerPlayer p) {
        return Voyage.Data.get(p.server).ledgers.getOrDefault(p.getUUID(), Ledger.EMPTY);
    }

    private static void seen(ServerPlayer p, Ledger.Line line) {
        Voyage.Data d = Voyage.Data.get(p.server);
        d.ledgers.put(p.getUUID(), of(p).seen(line));
        d.setDirty();
    }

    /** A post's screen opened there: what it buys, what it sells, what it holds, today. */
    static void post(ServerPlayer p, UUID town, String place) {
        seen(p, postNow(p, town, place));
    }

    private static Ledger.Line postNow(ServerPlayer p, UUID town, String place) {
        Map<String, Integer> buys = new LinkedHashMap<>();
        for (Spice s : Spice.values()) if (Empires.wants(p.server, place).contains(s)) buys.put(s.id, Empires.pays(p.server, town, place, s));
        String name = place.startsWith(Galaxies.STAR) ? EmpireRealms.starOf(p.server, place).map(Star::name).orElse(place) : Climates.name(place);
        String empire = Empires.postEmpire(p.server, place, town).flatMap(Empires::get).map(Empire::name).orElse("");
        Spice sells = Empires.nativeSpice(p.server, place).orElse(null);
        return new Ledger.Line("post:" + place, empire.isEmpty() ? name : name + " (" + empire + ")", WorldClock.day(p.server), false, buys,
                sells == null ? "" : sells.id, sells == null ? 0 : Empires.asks(p.server, town, place).orElse(0), sells == null ? 0 : Empires.stockLeft(p.server, town, place));
    }

    /** A colony's screen opened there: the spice it makes and how much is stored. */
    static void colony(ServerPlayer p, Outpost o) {
        seen(p, colonyNow(p, o));
    }

    /** What a place would show its visitor today, as a Price Radio aboard hears it. A post that is no more, or one whose empire is gone, keeps its old line. */
    private static Ledger.Line today(ServerPlayer p, Ledger.Line was) {
        if (was.colony()) return Voyage.Data.get(p.server).allOutposts().stream().filter(o -> was.place().equals("colony:" + o.key())).findFirst().map(o -> colonyNow(p, o)).orElse(was);
        String place = was.place().substring(was.place().indexOf(':') + 1);
        return Voyage.town(p).filter(t -> Empires.postEmpire(p.server, place, t.id()).isPresent()).map(t -> postNow(p, t.id(), place)).orElse(was);
    }

    private static Ledger.Line colonyNow(ServerPlayer p, Outpost o) {
        Spice s = Climates.spice(p.server, o.planet()).orElse(null);
        return new Ledger.Line("colony:" + o.key(), Climates.name(o.planet()), WorldClock.day(p.server), true, Map.of(),
                s == null ? "" : s.id, 0, s == null ? 0 : Empires.stored(p.server, o.town(), o.key()));
    }

    // ---- the Chart table ---------------------------------------------------------------------------------------

    /** The most places the table shows, how many jobs' creatures it shows, and how many of those a job has. */
    static final int PLACES = 16, LIVES = 3, BODIES = 5;

    /**
     * What hangs over the Chart table: every place with a job of the towns aboard, then those whose prices the reader has seen, newest first.
     * Each comes with how it looks, if the reader's team has charted its star, and how many jumps off it is.
     */
    static CompoundTag table(ServerPlayer p, ShipEntity ship, CompoundTag t) {
        Map<String, CompoundTag> places = new LinkedHashMap<>();
        for (Tag x : slate(p, ship)) {
            CompoundTag job = (CompoundTag) x;
            CompoundTag at = places.computeIfAbsent(job.getString("Place"), k -> new CompoundTag());
            ListTag jobs = at.getList("Jobs", Tag.TAG_COMPOUND);
            jobs.add(job);
            at.put("Jobs", jobs);
        }
        long today = WorldClock.day(p.server);
        boolean radio = AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.PRICE_RADIO);
        for (Ledger.Line was : of(p).lines()) {
            Ledger.Line l = radio ? today(p, was) : was;
            String id = l.place().substring(l.place().indexOf(':') + 1);
            if (l.colony()) id = Voyage.Data.get(p.server).allOutposts().stream().filter(o -> l.place().equals("colony:" + o.key())).map(Outpost::planet).findFirst().orElse("");
            if (id.isEmpty()) continue; // a colony that is no more
            CompoundTag at = places.computeIfAbsent(id, k -> new CompoundTag());
            if (!at.contains("Line")) at.put("Line", line(l, today));
        }
        Star here = Galaxies.at(p);
        double reach = Math.max(1, Jumps.reach(p));
        var known = Galaxies.known(p);
        ListTag out = new ListTag();
        int lives = 0;
        for (var e : places.entrySet()) {
            if (out.size() >= PLACES) break;
            Optional<Star> star = Landings.star(p.server, e.getKey()).or(() -> EmpireRealms.starOf(p.server, e.getKey()));
            CompoundTag at = e.getValue();
            looks(p, at, e.getKey(), star, star.isPresent() && known.get(star.get().address()) == dev.primordia.core.galaxy.Charting.State.CHARTED);
            star.ifPresent(s -> at.putInt("Jumps", (int) Math.ceil(s.distance(here) / reach - 1e-6)));
            for (Tag x : at.getList("Jobs", Tag.TAG_COMPOUND)) {
                CompoundTag job = (CompoundTag) x;
                if (lives >= LIVES || !job.getString("Kind").equals(dev.primordia.core.voyage.EmpireJob.Kind.SURVEY.id)) continue;
                lives++;
                at.put("Life", life(p, e.getKey(), Math.min(BODIES, job.getInt("Need"))));
            }
            out.add(at);
        }
        t.put("Places", out);
        CompoundTag now = new CompoundTag();
        String at = dev.primordia.neoforge.voyage.space.Deep.is(ship.level()) ? Galaxies.STAR + here.address()
                : Planets.entryAt(ship.level()).map(Map.Entry::getKey).orElse(dev.primordia.core.voyage.PlanetRules.HOME);
        looks(p, now, at, Optional.of(here), true);
        t.put("Here", now);
        return t;
    }

    /** A place's name and how it looks. A star is a star; a planet nobody of the team has been near is only a name. */
    private static void looks(ServerPlayer p, CompoundTag t, String id, Optional<Star> star, boolean known) {
        t.putString("Id", id);
        star.ifPresent(s -> t.putInt("Star", s.address()));
        if (id.startsWith(Galaxies.STAR)) {
            t.putString("Name", star.map(Star::name).orElse("?"));
            star.ifPresent(s -> t.putString("Kind", s.kind().id));
            return;
        }
        boolean home = id.equals(dev.primordia.core.voyage.PlanetRules.HOME);
        t.putString("Name", home ? "" : Climates.name(id));
        if (home || known) t.put("Face", dev.primordia.neoforge.voyage.space.Globes.face(p.server, id, p));
    }

    /** The species of a survey job's planet, those surveyed first, as many as the job wants. */
    private static ListTag life(ServerPlayer p, String planet, int n) {
        ListTag out = new ListTag();
        Set<String> firsts = PlanetLife.firsts(p, planet);
        Planets.get(planet).map(x -> PlanetLife.species(p.serverLevel(), x)).orElse(java.util.List.of()).stream()
                .sorted(java.util.Comparator.comparing(g -> !firsts.contains(dev.primordia.core.voyage.SurveyRules.SPECIES + g.id()))).limit(n).forEach(g -> out.add(body(g, firsts.contains(dev.primordia.core.voyage.SurveyRules.SPECIES + g.id()))));
        return out;
    }

    /** A species for a screen to draw, and whether it is known or only a shadow yet. */
    static CompoundTag body(dev.primordia.core.genome.Genome g, boolean known) {
        CompoundTag t = new CompoundTag();
        dev.primordia.neoforge.data.GenomeCodecs.GENOME.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, g).result().ifPresent(b -> t.put("Body", b));
        t.putBoolean("Known", known);
        t.putString("Name", known ? g.name() : "");
        return t;
    }

    private static CompoundTag line(Ledger.Line l, long today) {
        CompoundTag t = new CompoundTag();
        t.putLong("Ago", Ledger.ago(today, l));
        t.putBoolean("Colony", l.colony());
        CompoundTag buys = new CompoundTag();
        l.buys().forEach(buys::putInt);
        t.put("Buys", buys);
        t.putString("Sells", l.sells());
        t.putInt("Price", l.price());
        t.putInt("Stock", l.stock());
        return t;
    }

    /** The Job slate: the open jobs of the towns of everyone aboard, each with who gave it. */
    static ListTag slate(ServerPlayer p, ShipEntity ship) {
        Set<Town> towns = new LinkedHashSet<>();
        Voyage.town(p).ifPresent(towns::add);
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Voyage.town(sp).ifPresent(towns::add);
        int plot = Interiors.plotOf(p);
        if (plot > 0) for (ServerPlayer sp : p.server.getPlayerList().getPlayers()) if (Interiors.plotOf(sp) == plot) Voyage.town(sp).ifPresent(towns::add);
        ListTag out = new ListTag();
        UUID own = Voyage.town(p).map(Town::id).orElse(null);
        Set<UUID> done = new LinkedHashSet<>();
        for (Town town : towns) {
            if (!done.add(town.id())) continue;
            for (String giver : EmpireRealms.realms(p.server).keySet()) {
                for (Tag t : Jobs.peek(p, town.id(), giver, town.id().equals(own))) {
                    if (out.size() >= SLATE_ROWS) return out;
                    CompoundTag row = (CompoundTag) t;
                    row.putString("Giver", Empires.get(giver).map(Empire::name).orElse(giver));
                    row.putString("Town", town.name());
                    out.add(row);
                }
            }
        }
        return out;
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static CompoundTag write(Ledger l) {
        CompoundTag t = new CompoundTag();
        ListTag lines = new ListTag();
        for (Ledger.Line x : l.lines()) {
            CompoundTag e = new CompoundTag();
            e.putString("Place", x.place());
            e.putString("Name", x.name());
            e.putLong("Day", x.day());
            e.putBoolean("Colony", x.colony());
            CompoundTag buys = new CompoundTag();
            x.buys().forEach(buys::putInt);
            e.put("Buys", buys);
            e.putString("Sells", x.sells());
            e.putInt("Price", x.price());
            e.putInt("Stock", x.stock());
            lines.add(e);
        }
        t.put("Lines", lines);
        return t;
    }

    static Ledger read(CompoundTag t) {
        java.util.List<Ledger.Line> lines = new java.util.ArrayList<>();
        for (Tag x : t.getList("Lines", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (e.getString("Place").isEmpty()) continue;
            Map<String, Integer> buys = new LinkedHashMap<>();
            CompoundTag b = e.getCompound("Buys");
            for (String k : b.getAllKeys()) buys.put(k, b.getInt(k));
            lines.add(new Ledger.Line(e.getString("Place"), e.getString("Name"), e.getLong("Day"), e.getBoolean("Colony"), buys, e.getString("Sells"), e.getInt("Price"), e.getInt("Stock")));
        }
        return new Ledger(lines);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsForget(ServerPlayer p) {
        Voyage.Data.get(p.server).ledgers.remove(p.getUUID());
    }

    /** As if every line of a player's Ledger were written days ago, when nobody bought anything. */
    public static void forTestsAge(ServerPlayer p, int days) {
        Voyage.Data.get(p.server).ledgers.put(p.getUUID(), new Ledger(of(p).lines().stream().map(l -> new Ledger.Line(l.place(), l.name(), l.day() - days, l.colony(), Map.of(), l.sells(), l.price(), l.stock())).toList()));
    }

    public static CompoundTag forTestsTable(ServerPlayer p, ShipEntity ship) {
        return table(p, ship, new CompoundTag());
    }
}
