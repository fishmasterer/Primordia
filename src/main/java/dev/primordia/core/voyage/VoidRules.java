package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The dangers and surprises between and over the planets: Corsairs (raider ships), the one-off events that greet a
 * landing (a Derelict to loot, a meteor shower, an ion storm, a Fold), and what the new ship tools do about them.
 * Pure: the game layer rolls these with the world's random and acts on the answers.
 *
 * <p>Within the anti-grind contract: nothing here repeats on a timer you must answer, nothing is lost for good (a
 * ship is crippled, never destroyed), home is never raided, and a Landing Beacon is always safe ground.
 */
public final class VoidRules {
    private VoidRules() {}

    // ---- Corsairs -------------------------------------------------------------------------------------------

    /** A Corsair's hull. A Dart has 60, so two or three hits from a cannon-armed Dart's pulses go a long way. */
    public static final float CORSAIR_HULL = 30f;
    /** It fires a pulse this often, in ticks, while it has a target in range. */
    public static final int CORSAIR_FIRE_TICKS = 50;
    /** How far its pulse reaches. */
    public static final double CORSAIR_RANGE = 26;
    /** It circles at about this distance from its target. */
    public static final double CORSAIR_ORBIT = 14;
    /** A Corsair's pulse: this much hull damage, and it hits this often. */
    public static final float CORSAIR_DAMAGE = 4f;
    public static final double CORSAIR_ACCURACY = 0.7;
    /** It gives up and leaves when no target is within this range for {@link #CORSAIR_PATIENCE} seconds. */
    public static final double CORSAIR_LEASH = 64;
    public static final int CORSAIR_PATIENCE = 30;
    /** No Corsair spawns within this many blocks of a Landing Beacon: the beacon is always safe ground. */
    public static final int BEACON_SAFE = 48;

    /**
     * The chance, once a minute, that Corsairs find a pilot flying on a planet: none at home or at the Kiln, and more
     * the farther out the ring.
     */
    public static double corsairChance(int ring) {
        if (ring <= 0) return 0;
        return 0.05 * ring;
    }

    /** As above for a ship they find this often, in hundredths of the plain chance. */
    public static double corsairChance(int ring, int found) {
        return corsairChance(ring) * Math.max(0, Math.min(100, found)) / 100;
    }

    /**
     * The most Corsairs that come for a lone pilot. Three fighters beat an average starter pilot at every strength step
     * (the combat review's FightModel run), so a lone pilot meets at most two until players fly bigger ships (Sky, 23 Dec).
     */
    public static final int MOST_IN_PACK = 2;
    /** Each more piloted ship flying with them brings one more, up to this many in all. */
    public static final int MOST_IN_GROUP_PACK = 4;
    /** Piloted ships this near the one the pack finds fly together. */
    public static final double GROUP_RANGE = 64;

    /** How many come for a lone pilot: one at the first ranks, up to {@link #MOST_IN_PACK} later. */
    public static int corsairPack(int rank, Random r) {
        return corsairPack(rank, 1, r);
    }

    /**
     * How many come for pilots flying together: the lone pilot's pack, and one more for each more piloted ship, up to
     * {@link #MOST_IN_GROUP_PACK}. A ship with a pair of guns counts as two. So two ships meet one to three, never more than one more than either would alone.
     */
    public static int corsairPack(int rank, int ships, Random r) {
        int most = Math.min(dev.primordia.core.voyage.fight.RankScale.pack(rank), MOST_IN_PACK) + Math.max(0, ships - 1);
        return 1 + r.nextInt(Math.min(most, MOST_IN_GROUP_PACK));
    }

    /** What a downed Corsair drops: blaze rods, metal, sometimes a diamond. Item id to count. */
    public static Map<String, Integer> corsairLoot(Random r) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        out.put("minecraft:iron_ingot", 2 + r.nextInt(4));
        out.put("minecraft:blaze_rod", 1 + r.nextInt(2));
        if (r.nextDouble() < 0.4) out.put("minecraft:gunpowder", 1 + r.nextInt(3));
        if (r.nextDouble() < 0.15) out.put("minecraft:diamond", 1);
        if (r.nextDouble() < 0.1) out.put("minecraft:ender_pearl", 1);
        return out;
    }

    /** The find a player's first downed Corsair gives: the Ward shield, from its wreck. */
    public static final String CORSAIR_FIND = "corsair";

    // ---- ship tools -----------------------------------------------------------------------------------------

    /** What a Pulse cannon's hit does. Its reach, rate and price are in {@link BeltRules#tool}. */
    public static final float CANNON_DAMAGE = 7f;
    /** The Ward shield takes this share off every hit that isn't a crash, and mends the hull out of a fight. */
    public static final float WARD_BLOCKS = 0.5f;
    public static final int WARD_CALM_SECONDS = 8;
    /** The Survey scanner reads creatures this far around the ship. */
    public static final double SCANNER_RANGE = 20;

    /** A hit on a ship after its Ward shield, if one is up. */
    public static float afterWard(float amount, boolean ward) {
        return afterWard(amount, ward ? Math.round(WARD_BLOCKS * 100) : 0);
    }

    /** As above for a shield that takes this many hundredths off, 0 for none. */
    public static float afterWard(float amount, int shield) {
        return amount * (1 - shield / 100f);
    }

    // ---- one-off events -------------------------------------------------------------------------------------

    /** What can greet a landing. Each is a one-off: it never needs answering, and missing it costs nothing. */
    public enum Event {
        /** A wrecked ship on the ground nearby, with a chest of salvage and a distress ping. */
        DERELICT("derelict", 0),
        /** For a minute, stones burn down out of the sky and leave raw ore where they land. */
        METEOR_SHOWER("meteor_shower", 60),
        /** For two minutes, the high sky crackles: ships above the clouds take hits, and a Star scoop fills twice as fast. */
        ION_STORM("ion_storm", 120),
        /** A fold in space opens in the sky over the landing for five minutes: fly into it and it throws you to another planet. */
        FOLD("fold", 300);

        public final String id;
        /** How long it lasts, in seconds (0: it stays until looted). */
        public final int seconds;

        Event(String id, int seconds) {
            this.id = id;
            this.seconds = seconds;
        }

        public static java.util.Optional<Event> byId(String id) {
            for (Event e : values()) if (e.id.equals(id)) return java.util.Optional.of(e);
            return java.util.Optional.empty();
        }
    }

    /** The chance that a landing on a planet (not home, not the Kiln) brings an event. */
    public static final double EVENT_CHANCE = 0.4;

    /** Which event, if any, greets a landing. Farther rings lean to storms and folds. */
    public static java.util.Optional<Event> rollEvent(int ring, Random r) {
        if (ring <= 0 || r.nextDouble() >= EVENT_CHANCE) return java.util.Optional.empty();
        double x = r.nextDouble();
        if (x < 0.4) return java.util.Optional.of(Event.DERELICT);
        if (x < 0.65) return java.util.Optional.of(Event.METEOR_SHOWER);
        if (x < 0.85) return java.util.Optional.of(ring >= 2 ? Event.ION_STORM : Event.METEOR_SHOWER);
        return java.util.Optional.of(Event.FOLD);
    }

    /** Where a Derelict lies: this far from the landing, so it is a short flight and a find. */
    public static final int DERELICT_MIN = 70, DERELICT_MAX = 150;

    /** What a Derelict's chest holds: blaze rods, metal, and one rarer thing that helps you go farther. */
    public static Map<String, Integer> derelictLoot(int ring, Random r) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        out.put("minecraft:blaze_rod", 2 + r.nextInt(3));
        out.put("minecraft:iron_ingot", 4 + r.nextInt(6));
        out.put("minecraft:copper_ingot", 4 + r.nextInt(8));
        List<String> rare = new ArrayList<>(List.of("minecraft:ender_pearl", "minecraft:diamond", "minecraft:ender_eye", "minecraft:glowstone"));
        String pick = rare.get(r.nextInt(rare.size()));
        out.merge(pick, 1 + r.nextInt(Math.max(1, ring)), Integer::sum);
        return out;
    }

    /** A meteor falls every this many seconds near each player on a planet in a shower. */
    public static final int METEOR_EVERY = 3;
    /** What a meteor leaves: one or two raw ores. */
    public static Map<String, Integer> meteorLoot(Random r) {
        String[] ores = {"minecraft:raw_iron", "minecraft:raw_iron", "minecraft:raw_copper", "minecraft:raw_gold", "minecraft:quartz"};
        return Map.of(ores[r.nextInt(ores.length)], 1 + r.nextInt(2));
    }

    /** In an ion storm a ship above this height takes this much every {@link #ION_EVERY} seconds. */
    public static final int ION_ALTITUDE = 120;
    public static final float ION_DAMAGE = 3f;
    public static final int ION_EVERY = 5;

    // ---- Folds ----------------------------------------------------------------------------------------------

    /** A fold opens this far above the ground under it, and a ship within {@link #FOLD_REACH} blocks goes through. */
    public static final int FOLD_HEIGHT = 40;
    public static final double FOLD_REACH = 3.5;

    /**
     * Where a fold throws a ship: any other open planet with a world, chosen at random, past the drive's reach too. Not
     * home and not the Kiln, so it is a shortcut and a surprise, never the ending.
     */
    public static java.util.Optional<String> foldTarget(Map<String, Planet> planets, String here, Random r) {
        List<String> out = new ArrayList<>();
        for (var e : planets.entrySet()) {
            Planet p = e.getValue();
            if (!p.reachable() || p.ring() <= 0 || e.getKey().equals(here) || p.dimension().equals(here)) continue;
            out.add(e.getKey());
        }
        if (out.isEmpty()) return java.util.Optional.empty();
        java.util.Collections.sort(out);
        return java.util.Optional.of(out.get(r.nextInt(out.size())));
    }
}
