package dev.primordia.neoforge.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.StarBars.Door;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The star a town has set out to win, and by which way: picked on the star's card, one for the whole town, and kept in
 * {@code EmpireRealms.Data.marks} until the star is won or another is picked. While there is none, the map has a light on the nearest
 * star the town could win (space-remaster stars-introductions.md, "Beat 3 starts").
 */
public final class StarFollow {
    private StarFollow() {}

    /** The ways as the map names them. {@code PEOPLE} is a star of a planet's own people. */
    public enum Way { FORCE, INFLUENCE, TRADE, PEOPLE }

    public record Goal(int star, Way way) {}

    /** With this many stars a town knows how it is done, and the light goes out. */
    public static final int LEARNT = 4;

    private static String key(UUID town) { return Talks.mark("follow", town, ""); }

    static boolean follow(ServerPlayer p, String star, String way) {
        UUID town = Voyage.town(p).map(t -> t.id()).orElse(null);
        if (town == null || !star.startsWith(Galaxies.STAR)) return false;
        int address;
        Way by;
        try {
            address = Integer.parseInt(star.substring(Galaxies.STAR.length()));
            by = Way.valueOf(way.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (Galaxies.known(p).get(address) != Charting.State.CHARTED || won(p.server, town, address)) return false;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        d.marks.put(key(town), (long) address * Way.values().length + by.ordinal());
        d.setDirty();
        return true;
    }

    /** What the town follows, or empty once it has the star. */
    public static Optional<Goal> of(MinecraftServer server, UUID town) {
        Long at = EmpireRealms.Data.get(server).marks.get(key(town));
        if (at == null || at < 0) return Optional.empty();
        int n = Way.values().length, star = (int) (at / n);
        return won(server, town, star) ? Optional.empty() : Optional.of(new Goal(star, Way.values()[(int) (at % n)]));
    }

    private static boolean won(MinecraftServer server, UUID town, int star) {
        return town.equals(EmpireRealms.townStars(server).get(star));
    }

    /** For the map: what is followed, or else the star the light is on. {@code people} are the peoples' stars partly won. */
    static void chart(ServerPlayer p, UUID town, Map<Integer, Charting.State> known, CompoundTag people, CompoundTag t) {
        MinecraftServer server = p.server;
        Optional<Goal> goal = of(server, town);
        t.putInt("Follow", goal.map(Goal::star).orElse(-1));
        t.putInt("Light", goal.isPresent() || EmpireDeals.stars(server, town) >= LEARNT ? -1 : nearest(server, town, known, people));
    }

    /** The star nearest home that a way is open to, at least half: not an empire's home, which only war wins. */
    private static int nearest(MinecraftServer server, UUID town, Map<Integer, Charting.State> known, CompoundTag people) {
        Galaxy g = Galaxies.galaxy(server);
        Map<Integer, String> land = EmpireRealms.land(server);
        Set<String> open = new HashSet<>(), shut = new HashSet<>();
        return known.entrySet().stream().filter(e -> e.getValue() == Charting.State.CHARTED).map(Map.Entry::getKey).filter(star -> {
            if (people.contains("" + star)) return true;
            String holder = land.get(star);
            if (holder == null || shut.contains(holder)) return false;
            if (!open.contains(holder)) (wins(server, town, holder) ? open : shut).add(holder);
            return open.contains(holder) && Optional.ofNullable(EmpireRealms.realms(server).get(holder)).filter(r -> r.home() != star).isPresent();
        }).map(star -> g.star(star).orElse(null)).filter(java.util.Objects::nonNull).min(Comparator.comparingDouble((Star s) -> g.home().distance(s)).thenComparingInt(Star::address)).map(Star::address).orElse(-1);
    }

    private static boolean wins(MinecraftServer server, UUID town, String id) {
        if (Empires.get(id).filter(e -> !e.core()).isEmpty() || !dev.primordia.neoforge.faction.Relations.ledger(server).known(dev.primordia.core.faction.Side.town(town), Empire.side(id))) return false;
        Relation r = Empires.relation(server, town, id);
        return StarBars.trade(r.stance(), r.meter(), EmpireHails.pact(server, town, id)) != Door.SHUT
                || !StarInfluence.gave(server, town, id) && StarBars.influence(r.stance(), r.meter()) != Door.SHUT;
    }
}
