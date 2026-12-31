package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Beats;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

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

    /** {@code Town}, {@code Counts}, {@code Need}, {@code Worlds} (a star's address, and the level of the town's best world there) and {@code Routes} (stars, by twos). */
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
        return t;
    }

    private static Optional<Integer> star(ServerPlayer p, String planet, Set<Integer> known) {
        return Sicknesses.star(p.server, planet).map(dev.primordia.core.galaxy.Star::address).filter(known::contains);
    }
}
