package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the screens in a ship's rooms tell a player inside it, but for what the helm knows already: the world outside the door and
 * its dangers, what the hold carries, where the ship has been, the life of that world, who aboard is hurt, and which systems are
 * out. Names, counts and shares only, so it is small to send.
 *
 * @param world   the world the ship is at, "" for the home world
 * @param space   whether it is between worlds
 * @param dangers what gets at a body out there, and whether this player's keeps it off
 * @param cargo   the hold, as the Larder's door shows food
 * @param journey the last worlds it was at, the newest last
 * @param days    days since its rooms were first gone into
 * @param found   species of that world this player has surveyed, of {@code species}
 * @param names   the names of those found, as many as there is room for
 * @param crew    who is aboard and how well, the worst first; empty without a Sick bay
 * @param knocked power knocked out of each system, in {@link PowerSystem} order
 * @param plan    the ship from above, for the Engine room; empty without one
 * @param bound   whether a course is set or a warp under way
 * @param course  the name of what it is bound for, "" for a star nobody has charted
 */
public record ShipBoards(String world, boolean space, List<Danger> dangers, LarderShelf cargo, List<Stop> journey, int days, int found, int species,
                         List<String> names, List<Health> crew, List<Integer> knocked, List<Block> plan, boolean bound, String course) {
    public static final int STOPS = 3, CREW = 4, NAMES = 2, DANGERS = 5, PLAN = 400;

    public record Danger(String hazard, boolean kept) {}

    /** A world the ship was at, and the colour of its sky. */
    public record Stop(String world, int sky) {}

    /** Someone aboard, and their health from 0 to 1 in hundredths. */
    public record Health(String name, int share) {}

    /** One cell of the ship from above: how far along it from the nose, how far across, and its system by number, or -1 for none. */
    public record Block(int along, int across, int system) {}

    public static final ShipBoards EMPTY = new ShipBoards("", false, List.of(), LarderShelf.EMPTY, List.of(), 0, 0, 0, List.of(), List.of(), List.of(), List.of(), false, "");

    public ShipBoards {
        dangers = first(dangers, DANGERS);
        journey = List.copyOf(journey.subList(Math.max(0, journey.size() - STOPS), journey.size()));
        names = first(names, NAMES);
        crew = first(crew.stream().sorted(java.util.Comparator.comparingInt(Health::share).thenComparing(Health::name)).toList(), CREW);
        knocked = first(knocked, PowerSystem.values().length);
        plan = first(plan, PLAN);
    }

    private static <T> List<T> first(List<T> all, int most) {
        return List.copyOf(all.size() > most ? all.subList(0, most) : all);
    }

    /** The first system that has power knocked out, if any. */
    public Optional<PowerSystem> out() {
        for (PowerSystem s : PowerSystem.values()) if (s.ordinal() < knocked.size() && knocked.get(s.ordinal()) > 0) return Optional.of(s);
        return Optional.empty();
    }

    /** A design from above, its nose first and its left at 0. Where a system's module lies over or under others, that is what shows. */
    public static List<Block> plan(ShipLayout l) {
        Map<List<Integer>, Integer> at = new LinkedHashMap<>();
        int nose = Integer.MIN_VALUE, left = Integer.MAX_VALUE;
        for (ShipLayout.Placed p : l.modules()) {
            int system = p.variant().flatMap(PowerSystem::of).map(Enum::ordinal).orElse(-1);
            for (ShipLayout.Cell c : p.cells()) {
                at.merge(List.of(c.z(), c.x()), system, Math::max);
                nose = Math.max(nose, c.z());
                left = Math.min(left, c.x());
            }
        }
        List<Block> out = new ArrayList<>();
        for (var e : at.entrySet()) out.add(new Block(nose - e.getKey().get(0), e.getKey().get(1) - left, e.getValue()));
        out.sort(java.util.Comparator.comparingInt(Block::along).thenComparingInt(Block::across));
        return out;
    }
}
