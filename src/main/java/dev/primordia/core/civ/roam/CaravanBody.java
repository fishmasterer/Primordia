package dev.primordia.core.civ.roam;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

import java.util.Set;

/**
 * What the bodies that walk with a caravan make of it (docs/roaming-parties.md, "Whose body carries it"): each a share of the usual. The usual body is
 * the middle one of the peoples that cities have ({@code PeopleTests}).
 *
 * @param carries crates: a big, strong one carries more
 * @param pace    how soon it arrives
 * @param looks   how strong robbers take its guards for: they leave a frightening one alone. It makes the guards fight no better
 * @param seen    how far off robbers notice it: a small or quiet one slips by
 */
public record CaravanBody(double carries, double pace, double looks, double seen) {
    public static final CaravanBody USUAL = new CaravanBody(1, 1, 1, 1);

    /** The body whose every share is 1: its health and defence together, its speed, and its attack and defence together. */
    public static final double BULK = 20, SPEED = 0.26, TEETH = 10;
    private static final double SMALL = 0.75, FRIGHTENING = 1.3;

    public static CaravanBody of(Genome g, PartLookup parts) {
        CreatureProfile p = StatCalculator.profile(g, parts);
        return of(p.stats(), p.abilities());
    }

    public static CaravanBody of(Stats s, Set<String> abilities) {
        double bulk = Math.max(0, s.health() + s.defence()) / BULK, teeth = Math.max(0, s.attack() + s.defence()) / TEETH;
        return new CaravanBody(held(Math.sqrt(bulk), 0.75, 1.35), held(s.speed() / SPEED, 0.85, 1.2),
                abilities.contains(Abilities.INTIMIDATE) ? FRIGHTENING : held(Math.sqrt(teeth), 0.8, 1.2),
                abilities.contains(Abilities.STEALTH) ? 0.5 : bulk < SMALL ? 0.75 : 1);
    }

    private static double held(double n, double least, double most) { return Math.max(least, Math.min(most, n)); }

    /** Crates it carries, of what a caravan of its size usually does. */
    public int room(int usual) { return Math.max(1, (int) Math.round(carries * usual)); }

    /** What it is, for the words {@code caravan.body.*}: the one thing that stands out most. */
    public String word() {
        return looks >= FRIGHTENING ? "frightening" : seen <= 0.5 ? "quiet" : carries >= 1.15 ? "broad" : pace >= 1.1 ? "swift" : seen < 1 ? "small" : "plain";
    }
}
