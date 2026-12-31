package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Beats;
import dev.primordia.core.voyage.BestPost;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A town's own nation on the galaxy map, sent with it under {@code Nation}: which holder it is, the stars that count as its
 * own ({@link SpaceGoals#stars}), how far its worlds have come and where its spice goes. Nothing is saved.
 */
final class NationMap {
    private NationMap() {}

    /** {@code Town}, {@code Counts}, {@code Need}, {@code Worlds} (a star's address, and the level of the town's best world there) {@code Routes} (stars, by twos) and {@code Best}, the Trade Post that pays best for the pilot's spice ({@link #best}). */
    static CompoundTag chart(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putInt("Need", Beats.STARS);
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return t;
        Set<Integer> known = Galaxies.known(p).keySet();
        t.putString("Town", EmpireLand.TOWN + town.id());
        t.putIntArray("Counts", SpaceGoals.stars(p.server, town.id()).stream().filter(known::contains).sorted().toList());
        Map<Integer, TerraRules.Stage> worlds = new TreeMap<>();
        Set<Long> routes = new TreeSet<>();
        for (Outpost o : Voyage.Data.get(p.server).outposts(town.id()).values()) {
            Optional<Integer> star = star(p, o.planet(), known), sells = o.sells().isEmpty() ? Optional.empty() : star(p, o.sells(), known);
            if (star.isEmpty()) continue;
            worlds.merge(star.get(), Climates.stage(p.server, o.planet()), (a, b) -> a.compareTo(b) >= 0 ? a : b);
            if (sells.isPresent() && !sells.get().equals(star.get())) routes.add((long) star.get() << 32 | sells.get());
        }
        CompoundTag best = new CompoundTag();
        worlds.forEach((star, stage) -> best.putString("" + star, stage.name().toLowerCase(java.util.Locale.ROOT)));
        t.put("Worlds", best);
        t.putIntArray("Routes", routes.stream().flatMap(r -> java.util.stream.Stream.of((int) (r >> 32), (int) (long) r)).toList());
        best(p, town, known).ifPresent(b -> t.put("Best", b));
        return t;
    }

    /**
     * Where the spice in the pilot's hold brings most today, or with none there, what waits in their colonies' stores. Only prices they
     * could know: of the spices their colonies give, which a colony's page lists for every Trade Post, and those they saw at a post
     * today, or at any time with a Price Radio aboard. {@code Star}, {@code Planet}, {@code Name}, {@code Spice}, {@code Pays} and {@code Held} (whether it is aboard).
     */
    private static Optional<CompoundTag> best(ServerPlayer p, Town town, Set<Integer> known) {
        Map<Spice, Integer> aboard = new EnumMap<>(Spice.class), stored = new EnumMap<>(Spice.class);
        ShipEntity ship = Cargo.shipOf(p).orElse(null);
        if (ship != null) for (Spice s : Spice.values()) aboard.put(s, Cargo.count(ship, Empires.item(s)) / SpiceRules.LOT);
        Set<Spice> ours = EnumSet.noneOf(Spice.class);
        for (Outpost o : Voyage.Data.get(p.server).outposts(town.id()).values()) Climates.spice(p.server, o.planet()).ifPresent(s -> {
            ours.add(s);
            stored.merge(s, Empires.stored(p.server, town.id(), o.key()), Integer::sum);
        });
        boolean held = aboard.values().stream().anyMatch(n -> n > 0), radio = ship != null && AddOns.has(ship, AddOn.PRICE_RADIO);
        Map<Spice, Integer> lots = held ? aboard : stored;
        if (lots.values().stream().noneMatch(n -> n > 0)) return Optional.empty();
        long today = WorldClock.day(p.server);
        Set<String> seen = Ledgers.of(p).lines().stream().filter(l -> !l.colony() && (radio || l.day() == today)).map(l -> l.place().substring(l.place().indexOf(':') + 1)).collect(java.util.stream.Collectors.toSet());
        Set<String> listed = new TreeSet<>(Empires.owners(p.server).keySet()), posts = new TreeSet<>(listed);
        posts.addAll(seen);
        List<BestPost.Price> prices = new ArrayList<>();
        for (String post : posts) {
            if (!trades(p, town, post) || place(p, post).filter(s -> known.contains(s.address())).isEmpty()) continue;
            for (Spice s : lots.keySet()) if (seen.contains(post) || listed.contains(post) && ours.contains(s)) prices.add(new BestPost.Price(post, s, Empires.pays(p.server, town.id(), post, s)));
        }
        return BestPost.of(lots, prices).map(b -> {
            CompoundTag t = new CompoundTag();
            Star at = place(p, b.post()).orElseThrow();
            boolean star = b.post().startsWith(Galaxies.STAR);
            t.putInt("Star", at.address());
            t.putString("Planet", star ? "" : b.post());
            t.putString("Name", star ? at.name() : Climates.name(b.post()));
            t.putString("Spice", b.spice().id);
            t.putInt("Pays", b.pays());
            t.putBoolean("Held", held);
            return t;
        });
    }

    /** Whether a post is there and trades with the town: not one of an empire at war with it, nor on a planet nobody can go to. */
    private static boolean trades(ServerPlayer p, Town town, String post) {
        String empire = Empires.postEmpire(p.server, post, town.id()).orElse(null);
        if (empire == null || !Planets.get(post).map(Planet::reachable).orElse(true)) return false;
        Side a = Side.town(town.id()), b = Empire.side(empire);
        if (!Relations.ledger(p.server).known(a, b)) return !Empires.get(empire).map(Empire::core).orElse(true);
        return EmpireRules.trades(Relations.get(p.server, a, b).stance());
    }

    private static Optional<Star> place(ServerPlayer p, String post) {
        return Galaxies.starTarget(post).flatMap(a -> Galaxies.galaxy(p.server).star(a)).or(() -> Sicknesses.star(p.server, post));
    }

    private static Optional<Integer> star(ServerPlayer p, String planet, Set<Integer> known) {
        return Sicknesses.star(p.server, planet).map(dev.primordia.core.galaxy.Star::address).filter(known::contains);
    }
}
