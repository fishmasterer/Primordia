package dev.primordia.core.civ.war;

import dev.primordia.core.civ.war.GuardRules.Kit;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every troop there is (docs/squads.md): four kinds of four tiers, and from tier III on two branches of each. A name is
 * translated by {@code primordia.troop.<id>}. Health and damage are a share of the species' own body, and the {@code troops}
 * section of {@code civ_tuning.json} can change them ({@code "chargers_damage": 137}); speed goes by the kind.
 */
public enum Troop {
    SHELLBACKS(Kit.WARDEN, 1, 0, 115, 62), PLATEBEARERS(Kit.WARDEN, 2, 0, 150, 80),
    SHIELDBACKS(Kit.WARDEN, 3, 1, 208, 88), BULWARKS(Kit.WARDEN, 4, 1, 285, 95),
    SHOVERS(Kit.WARDEN, 3, 2, 164, 110), GATEKEEPERS(Kit.WARDEN, 4, 2, 208, 130),

    SCRAPPERS(Kit.BRAWLER, 1, 0, 79, 79), MAULERS(Kit.BRAWLER, 2, 0, 100, 100),
    CHARGERS(Kit.BRAWLER, 3, 1, 110, 137), RAVAGERS(Kit.BRAWLER, 4, 1, 130, 172),
    CLIMBERS(Kit.BRAWLER, 3, 2, 137, 110), WALLBREAKERS(Kit.BRAWLER, 4, 2, 172, 130),

    SLINGERS(Kit.WATCHER, 1, 0, 65, 74), SHARPEYES(Kit.WATCHER, 2, 0, 80, 100),
    FIREBRANDS(Kit.WATCHER, 3, 1, 88, 137), FIRESTORMS(Kit.WATCHER, 4, 1, 107, 166),
    FARSHOTS(Kit.WATCHER, 3, 2, 99, 120), LONGWATCHES(Kit.WATCHER, 4, 2, 119, 154),

    SPRINTERS(Kit.RUNNER, 1, 0, 65, 74), HARRIERS(Kit.RUNNER, 2, 0, 85, 95),
    SLASHERS(Kit.RUNNER, 3, 1, 93, 131), WHIRLWINDS(Kit.RUNNER, 4, 1, 107, 166),
    CHASERS(Kit.RUNNER, 3, 2, 110, 110), OUTRUNNERS(Kit.RUNNER, 4, 2, 142, 125);

    public final Kit kind;
    /** 1 to 4. */
    public final int tier;
    /** 1 or 2 from tier III on, 0 below it. */
    public final int branch;
    private final int usualHealth, usualDamage;
    private static volatile Map<String, Double> changed = Map.of();

    Troop(Kit kind, int tier, int branch, int health, int damage) {
        this.kind = kind;
        this.tier = tier;
        this.branch = branch;
        this.usualHealth = health;
        this.usualDamage = damage;
    }

    /** The troop of a kind at a tier; one from tier III on that chose no branch is of the first. */
    public static Troop of(Kit kind, int tier, int branch) {
        int t = Math.max(1, Math.min(4, tier)), b = t < 3 ? 0 : branch == 2 ? 2 : 1;
        for (Troop x : values()) if (x.kind == kind && x.tier == t && x.branch == b) return x;
        throw new IllegalStateException(kind + " " + tier + " " + branch);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What its species' health, damage and speed are multiplied by. */
    public double health() {
        return changed.getOrDefault(id() + "_health", (double) usualHealth) / 100;
    }

    public double damage() {
        return changed.getOrDefault(id() + "_damage", (double) usualDamage) / 100;
    }

    public double speed() {
        return kind.speed;
    }

    /** Whether it has what the first or second branch of its kind can do, which tier IV keeps. */
    public boolean has(Kit k, int b) {
        return kind == k && branch == b;
    }

    /** Reads the section: only names of a troop with {@code _health} or {@code _damage} after it; others go into {@code problems}. */
    public static Map<String, Double> read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> out = new LinkedHashMap<>();
        section.forEach((name, n) -> {
            boolean known = false;
            for (Troop t : values()) known |= name.equals(t.id() + "_health") || name.equals(t.id() + "_damage");
            if (!known) problems.add("unknown troops number " + name);
            else if (Double.isFinite(n)) out.put(name, Math.max(5, Math.min(1000, n)));
        });
        return out;
    }

    public static void use(Map<String, Double> numbers) {
        changed = Map.copyOf(numbers);
    }
}
