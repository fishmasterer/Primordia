package dev.primordia.neoforge.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.StarBars.Door;
import dev.primordia.neoforge.faction.Relations;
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

    public record Aim(int star, Way way) {}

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
    public static Optional<Aim> of(MinecraftServer server, UUID town) {
        Long at = EmpireRealms.Data.get(server).marks.get(key(town));
        if (at == null || at < 0) return Optional.empty();
        int n = Way.values().length, star = (int) (at / n);
        return won(server, town, star) ? Optional.empty() : Optional.of(new Aim(star, Way.values()[(int) (at % n)]));
    }

    private static boolean won(MinecraftServer server, UUID town, int star) {
        return town.equals(EmpireRealms.townStars(server).get(star));
    }

    /** The tracker's line about it: what fills its bar, or what opens the way first. */
    public static Optional<Goal> line(MinecraftServer server, UUID town) {
        Aim at = of(server, town).orElse(null);
        Star s = at == null ? null : Galaxies.galaxy(server).star(at.star).orElse(null);
        if (s == null) return Optional.empty();
        if (at.way == Way.PEOPLE) return Optional.of(new Goal("Win " + s.name() + ": become Allied with every camp or city there", 0, 1));
        String id = EmpireRealms.land(server).getOrDefault(at.star, "");
        Empire e = Empires.get(id).filter(x -> !x.core()).orElse(null);
        if (e == null) return Optional.empty(); // nobody's now, or another town's
        Relation r = Empires.relation(server, town, id);
        boolean pact = EmpireHails.pact(server, town, id);
        return Optional.of(switch (at.way) {
            case FORCE -> new Goal("Win " + s.name() + " by Force: " + (r.stance() == Stance.WAR ? "beat every city there" : "it takes a war with " + e.name()), 0, 1);
            case INFLUENCE -> StarBars.influence(r.stance(), r.meter()) == Door.OPEN
                    ? new Goal("Win a star by Influence: stay allies with " + e.name() + " and help them", (int) StarInfluence.value(server, town, id), StarBars.FULL)
                    : new Goal("Win a star by Influence: ally with " + e.name(), 0, 1);
            default -> StarBars.trade(r.stance(), r.meter(), pact) != Door.OPEN ? new Goal("Win " + s.name() + " by Trade: sign a pact with " + e.name(), 0, 1)
                    : EmpireDeals.bar(server, town, id) >= StarBars.FULL ? new Goal("Win " + s.name() + " by Trade: hail them there and make an offer", 0, 1)
                    : new Goal("Win " + s.name() + " by Trade: sell them spice, by hand or by route", EmpireDeals.bar(server, town, id), StarBars.FULL);
        });
    }

    /** For the map: what is followed, or else the star the light is on. {@code people} are the peoples' stars partly won. */
    static void chart(ServerPlayer p, UUID town, Map<Integer, Charting.State> known, CompoundTag people, CompoundTag t) {
        MinecraftServer server = p.server;
        Optional<Aim> goal = of(server, town);
        t.putInt("Follow", goal.map(Aim::star).orElse(-1));
        t.putInt("Light", goal.isPresent() || SpaceGoals.stars(server, town).size() >= LEARNT ? -1 : nearest(server, town, known, people));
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
        if (Empires.get(id).filter(e -> !e.core()).isEmpty() || !Relations.ledger(server).known(Side.town(town), Empire.side(id))) return false;
        Relation r = Empires.relation(server, town, id);
        return StarBars.trade(r.stance(), r.meter(), EmpireHails.pact(server, town, id)) != Door.SHUT
                || !StarInfluence.gave(server, town, id) && StarBars.influence(r.stance(), r.meter()) != Door.SHUT;
    }
}
