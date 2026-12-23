package dev.primordia.core.voyage.mind;

import dev.primordia.core.faction.Bands;
import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.Temperament;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Empires with minds (brief I): which empires are awake, who takes a turn at a dawn, what each act does, what the
 * empires remember of each other, raids, and the dawn's upkeep. Only the empires within reach of a player act, as in
 * Spore, so with nobody on the galaxy stands still. Pure: it moves the {@link World} it is given and reports what
 * happened; the game keeps the world's maps in its saved data.
 */
public final class EmpireTurns {
    private EmpireTurns() {}

    /** What one empire's fixed opinion of another loses when either cools toward the other's temperament. */
    public static final int COOLS = -20;
    /** Each point of the two temperaments' drift is worth this much of their fixed opinion. */
    public static final int DRIFT = 5;
    /**
     * Spore's "allies share enemies": two empires where one is friendly with a town (its top band) and the other
     * dislikes or hates it (the bottom two) think this much less of each other while it holds (Spore: -10 of 20).
     */
    public static final int SHARED_ENEMY = -50;
    /** What a won raid takes from the victim's treasury, at most. */
    public static final int LOOT = 60;

    /** A raid made at a dawn: settled at the next by strength, unless a player sees it fought. */
    public record Raid(String raider, String victim, int star, long day) {}

    /** The pairs of a world's realms and towns an empire may deal with; the game's towns are shielded until I2's rules open them. */
    public interface Towns {
        /** Whether an empire may act toward a town now. */
        boolean open(String empire, String town);

        Towns NONE = (e, t) -> false;
    }

    /** Everything a turn reads and moves. The maps are the game's own, so a turn changes the saved world. */
    public static final class World implements EmpireMind.View {
        public final Galaxy galaxy;
        public final Map<String, EmpireGen.Realm> realms;
        /** Star address to its holder (an empire's id or a town's). */
        public final Map<Integer, String> land;
        /** Stars of empires that are raw colonies, settled and not yet developed. */
        public final Set<Integer> raw;
        /** What one empire remembers of another, keyed {@link #mind}. */
        public final Map<String, Memories.Bond> minds;
        public final Map<String, Long> treasury;
        public final Map<String, Means> means;
        public final List<Raid> raids;
        public final RelationLedger ledger;
        public final long seed;
        /** Stars nobody may settle (towns' colonies), and the stars players are at now. */
        public Set<Integer> closed = Set.of(), playerAt = Set.of();
        /** Each town's meter with each empire it has met: town holder ({@link EmpireLand#TOWN} and id) to empire id to meter. */
        public Map<String, Map<String, Integer>> townMeters = Map.of();
        /** Trade pacts each empire has with towns. */
        public Map<String, Integer> pacts = Map.of();
        public Towns towns = Towns.NONE;
        /** Stars no empire holds that a town counts as its own (its colonies'), by town holder: what an empire's turn may act toward. */
        public Map<Integer, String> townAt = Map.of();
        /** The empires that are no realm (the Gloam), so their wars keep their fixed rule. */
        public Map<String, Empire> core = Map.of();
        /** The world clock and a day's ticks on it, for the ledger's stance times. */
        public long now, dayTicks = 24000;

        public World(Galaxy galaxy, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, Set<Integer> raw, Map<String, Memories.Bond> minds,
                     Map<String, Long> treasury, Map<String, Means> means, List<Raid> raids, RelationLedger ledger, long seed) {
            this.galaxy = galaxy;
            this.realms = realms;
            this.land = land;
            this.raw = raw;
            this.minds = minds;
            this.treasury = treasury;
            this.means = means;
            this.raids = raids;
            this.ledger = ledger;
            this.seed = seed;
        }

        public Empire empire(String id) {
            EmpireGen.Realm r = realms.get(id);
            return r == null ? null : r.empire();
        }

        public Means means(String id) {
            return means.computeIfAbsent(id, k -> Means.of(seed, k, realms.containsKey(k) ? realms.get(k).empire().temperament() : Temperament.PLAIN));
        }

        @Override public Galaxy galaxy() { return galaxy; }

        @Override public String holder(int star) {
            String h = land.get(star);
            return h != null ? h : townAt.get(star);
        }

        @Override public boolean raw(int star) { return raw.contains(star); }

        @Override public boolean closed(int star) { return closed.contains(star); }

        @Override public boolean playerAt(int star) { return playerAt.contains(star); }

        /** Relations and stars by holder as last read, until the turn changes the ledger or the land ({@link #touched}). */
        private final Map<String, Map<String, Relation>> rel = new HashMap<>();
        private Map<String, List<Integer>> stars;

        /** Forgets what was read of the ledger and the land: call after changing either. */
        public void touched() {
            rel.clear();
            stars = null;
        }

        Relation relation(String self, String holder) {
            Map<String, Relation> m = rel.computeIfAbsent(self, k -> new HashMap<>());
            Relation r = m.get(holder);
            if (r == null) m.put(holder, r = ledger.get(Empire.side(self), side(holder)));
            return r;
        }

        @Override public int opinion(String self, String holder) {
            return relation(self, holder).meter();
        }

        @Override public Stance stance(String self, String holder) {
            return relation(self, holder).stance();
        }

        @Override public boolean open(String self, String town) { return towns.open(self, town); }

        @Override public boolean aggressive(String empire) {
            Empire e = empire(empire);
            return e != null && e.temperament().fights();
        }

        @Override public List<Integer> starsOf(String empire) {
            if (stars == null) {
                stars = new HashMap<>();
                land.forEach((a, h) -> stars.computeIfAbsent(h, k -> new ArrayList<>()).add(a));
            }
            return stars.getOrDefault(empire, List.of());
        }

        @Override public long treasury(String empire) {
            return treasury.computeIfAbsent(empire, k -> (long) means(k).startTreasury());
        }

        public void spend(String empire, long credits) {
            treasury.put(empire, Math.max(0, treasury(empire) - credits));
        }
    }

    /** The ledger side of a holder: an empire, or a town. */
    public static Side side(String holder) {
        if (EmpireMind.town(holder)) return Side.town(java.util.UUID.fromString(holder.substring(EmpireLand.TOWN.length())));
        return Empire.side(holder);
    }

    /** The key of what {@code who} remembers of {@code of}. */
    public static String mind(String who, String of) {
        return who + ">" + of;
    }

    // ---- who acts ---------------------------------------------------------------------------------------------

    /** The empires awake at a dawn: every one holding a star within reach of one of these (players' systems, their towns' colonies). */
    public static Set<String> awake(World w, Collection<Integer> around) {
        Set<Integer> near = new java.util.HashSet<>();
        for (int a : around) {
            near.add(a);
            for (int n : StarReach.near(w.galaxy, a)) near.add(n);
        }
        Set<String> out = new TreeSet<>();
        for (int a : near) {
            String h = w.land.get(a);
            if (h != null && w.realms.containsKey(h)) out.add(h);
        }
        return out;
    }

    /** Which awake empires take a turn this dawn, in the order they take it: each by its temperament's chance, seeded by empire and day. */
    public static List<String> queue(World w, Collection<String> awake, long day) {
        List<String> out = new ArrayList<>();
        for (String id : new TreeSet<>(awake)) {
            Empire e = w.empire(id);
            if (e == null || e.core()) continue;
            double chance = MindWeights.of(e.trait()).turnChance();
            long h = SpiceRules.mix(w.seed ^ SpiceRules.mix(id.hashCode() * 0x632BE59BD9B4E019L + day * 0x9E3779B97F4A7C15L));
            if ((h >>> 11) * 0x1.0p-53 < chance) out.add(id);
        }
        return out;
    }

    // ---- a turn -----------------------------------------------------------------------------------------------

    /** What a turn did, beside the news: the choice, if any; for I2, a choice toward a town is left to the game. */
    public record Turn(EmpireMind.Decision decision, List<EmpirePolitics.Event> events) {}

    /** One empire takes its turn. A choice toward a town is decided here but done by the game ({@code events} is then empty). */
    public static Turn turn(World w, String id, long day) {
        Empire e = w.empire(id);
        if (e == null || e.core()) return new Turn(EmpireMind.Decision.NOTHING, List.of());
        EmpireMind.Decision d = EmpireMind.decide(w, id, MindWeights.of(e.trait()), w.seed, day);
        List<EmpirePolitics.Event> out = new ArrayList<>();
        if (d.choice().isEmpty()) return new Turn(d, out);
        EmpireMind.Choice c = d.choice().get();
        if (EmpireMind.town(c.target())) return new Turn(d, out); // the game does what an act toward a town means
        MindWeights weights = MindWeights.of(e.trait());
        w.spend(id, weights.cost(c.act()));
        switch (c.act()) {
            case SETTLE -> {
                w.land.put(c.star(), id);
                w.touched();
                w.raw.add(c.star());
                out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_SETTLED, id, "", EmpireLand.STAR + c.star(), day));
            }
            case DEVELOP -> {
                w.raw.remove(c.star());
                out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.DEVELOPED, id, "", EmpireLand.STAR + c.star(), day));
            }
            case RAID -> {
                // A raid that would start a war keeps the one-change-a-day rule, as any declaration does.
                Relation r = w.ledger.get(Empire.side(id), Empire.side(c.target()));
                if (r.stance() != Stance.WAR && r.stanceSince() > 0 && w.now - r.stanceSince() < w.dayTicks) break;
                out.addAll(raid(w, id, c.target(), c.star(), day));
            }
            case ALLY -> out.addAll(toward(w, id, c.target(), true, day));
            case WAR -> out.addAll(toward(w, id, c.target(), false, day));
        }
        return new Turn(d, out);
    }

    /** A raid is made: war is declared if it wasn't, the victim remembers it, and it is settled at the next dawn. */
    public static List<EmpirePolitics.Event> raid(World w, String raider, String victim, int star, long day) {
        List<EmpirePolitics.Event> out = new ArrayList<>();
        if (declare(w, raider, victim)) {
            feel(w, victim, raider, EmpireDeeds.DECLARED_WAR, day);
            out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.WAR, raider, victim, "", day));
        }
        feel(w, victim, raider, EmpireDeeds.RAIDED, day);
        sync(w, raider, victim);
        w.raids.add(new Raid(raider, victim, star, day));
        out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.RAID, raider, victim, EmpireLand.STAR + star, day));
        return out;
    }

    /**
     * Toward another empire: be nice or be nasty, which both remember; then an alliance if the curve on their opinion
     * is over one half, or war if the actor's opinion is at or under its war line.
     */
    public static List<EmpirePolitics.Event> toward(World w, String self, String other, boolean nice, long day) {
        List<EmpirePolitics.Event> out = new ArrayList<>();
        String kind = nice ? EmpireDeeds.BE_NICE : EmpireDeeds.BE_NASTY;
        feel(w, self, other, kind, day);
        feel(w, other, self, kind, day);
        sync(w, self, other);
        Side a = Empire.side(self), b = Empire.side(other);
        Relation r = w.ledger.get(a, b);
        if (r.stanceSince() > 0 && w.now - r.stanceSince() < w.dayTicks) return out; // one change a day
        if (nice && r.stance() == Stance.NEUTRAL && EmpireMind.allianceCurve(r.meter()) > 0.5) {
            w.ledger.restore(a, b, r.withStance(Stance.ALLIED, Math.max(1, w.now)));
            w.touched();
            out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.ALLIANCE, self, other, "", day));
        } else if (!nice && r.stance() != Stance.WAR && r.meter() <= w.empire(self).temperament().warAt()) {
            declare(w, self, other);
            feel(w, other, self, EmpireDeeds.DECLARED_WAR, day);
            sync(w, self, other);
            out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.WAR, self, other, "", day));
        }
        return out;
    }

    /** War between two empires, if it isn't already: returns whether it was declared now. */
    static boolean declare(World w, String a, String b) {
        Side sa = Empire.side(a), sb = Empire.side(b);
        Relation r = w.ledger.get(sa, sb);
        if (r.stance() == Stance.WAR) return false;
        w.ledger.restore(sa, sb, r.withStance(Stance.WAR, Math.max(1, w.now)));
        w.touched();
        return true;
    }

    // ---- what empires remember of each other ------------------------------------------------------------------

    /** The bond of what one empire remembers of another; a pair from before minds brings its meter in as one memory each way. */
    public static Memories.Bond bond(World w, String who, String of) {
        Memories.Bond b = w.minds.get(mind(who, of));
        if (b != null) return b;
        Memories.Bond mine = new Memories.Bond(), theirs = new Memories.Bond();
        int meter = w.ledger.meter(Empire.side(who), Empire.side(of)), fixed = fixed(w, who, of);
        if (w.ledger.known(Empire.side(who), Empire.side(of))) {
            mine.memories.putAll(Memories.migrate(meter, fixed, 0, EmpireDeeds.OLD_STANDING, EmpireDeeds.OLD_GRUDGE));
            theirs.memories.putAll(Memories.migrate(meter, fixed, 0, EmpireDeeds.OLD_STANDING, EmpireDeeds.OLD_GRUDGE));
        }
        w.minds.put(mind(who, of), mine);
        w.minds.putIfAbsent(mind(of, who), theirs);
        return mine;
    }

    /** One empire remembers a deed of another's, by its own temperament's row of that kind. */
    public static Memories.Added feel(World w, String who, String of, String kind, long day) {
        Empire e = w.empire(who);
        if (e == null) return Memories.Added.NOTHING;
        return Memories.add(bond(w, who, of).memories, kind, DeedKind.row(kind, e.trait()), 1, day, "");
    }

    /**
     * The part of two empires' opinion that is no memory: their temperaments' drift, a cooling, and Spore's "allies
     * share enemies" while it holds.
     */
    public static int fixed(World w, String a, String b) {
        Empire ea = w.empire(a), eb = w.empire(b);
        if (ea == null || eb == null) return 0;
        Temperament ta = ea.temperament(), tb = eb.temperament();
        int f = DRIFT * (ta.drift() + tb.drift());
        if (ta.cools().contains(eb.trait()) || tb.cools().contains(ea.trait())) f += COOLS;
        if (sharesEnemy(w, a, b)) f += SHARED_ENEMY;
        return f;
    }

    /** Whether, for some town, one of the two is in its top band and the other in its bottom two. */
    public static boolean sharesEnemy(World w, String a, String b) {
        Bands bands = Bands.current();
        for (Map<String, Integer> m : w.townMeters.values()) {
            Integer ma = m.get(a), mb = m.get(b);
            if (ma == null || mb == null) continue;
            Reputation.Band ba = bands.band(ma), bb = bands.band(mb);
            if (ba == Reputation.Band.ALLIED && bb.ordinal() <= Reputation.Band.WARY.ordinal()) return true;
            if (bb == Reputation.Band.ALLIED && ba.ordinal() <= Reputation.Band.WARY.ordinal()) return true;
        }
        return false;
    }

    /** Two empires' opinion of each other: each one's fixed part and memories, the two averaged. */
    public static int opinion(World w, String a, String b) {
        int f = fixed(w, a, b);
        Memories.Bond ab = bond(w, a, b), ba = bond(w, b, a);
        int x = Memories.total(f, ab.memories.values()), y = Memories.total(f, ba.memories.values());
        int o = (int) Math.round((x + y) / 2.0);
        // A truce: while either remembers the last war, the pair stays no lower than where peace left it, so a low
        // fixed part (a shared enemy) can't put them straight back under a war line.
        if (ab.memories.containsKey(EmpireDeeds.WAS_AT_WAR) || ba.memories.containsKey(EmpireDeeds.WAS_AT_WAR)) o = Math.max(o, EmpirePolitics.AFTER_WAR);
        return o;
    }

    /** Writes a pair's opinion to the ledger. An alliance that falls far enough ends there. */
    public static void sync(World w, String a, String b) {
        Side sa = Empire.side(a), sb = Empire.side(b);
        int want = opinion(w, a, b), before = w.ledger.meter(sa, sb);
        if (want != before || !w.ledger.known(sa, sb)) w.ledger.change(sa, sb, want - before, w.now);
        w.touched();
    }

    // ---- strength ---------------------------------------------------------------------------------------------

    /** An empire's strength now: its stars, its arms and its allies. */
    public static int strength(World w, String id) {
        int allies = 0;
        for (var e : w.ledger.relationsOf(Empire.side(id)).entrySet())
            if (e.getKey().is(Empire.SIDE) && e.getValue().stance() == Stance.ALLIED) allies++;
        return Means.strength(w.starsOf(id).size(), w.means(id).arms(), allies);
    }

    /** Whether the first wins a fight nobody watched: in proportion to the two strengths, by a draw from {@code salt}. */
    public static boolean wins(int a, int b, long salt) {
        double p = (double) a / (a + b);
        return new SplittableRandom(salt).nextDouble() < p;
    }

    /** The outcome of a raid: the raider takes what it can, and a won raid leaves the world raw again. */
    public static EmpirePolitics.Event settleRaid(World w, Raid r, boolean raiderWon, long day) {
        w.raids.remove(r);
        if (!raiderWon || !r.victim().equals(w.land.get(r.star()))) return new EmpirePolitics.Event(EmpirePolitics.Kind.RAID_HELD, r.raider(), r.victim(), EmpireLand.STAR + r.star(), day);
        long took = Math.min(LOOT, w.treasury(r.victim()));
        w.spend(r.victim(), took);
        w.treasury.put(r.raider(), Math.min(Means.TREASURY_MAX, w.treasury(r.raider()) + took));
        w.raw.add(r.star());
        w.touched();
        return new EmpirePolitics.Event(EmpirePolitics.Kind.RAID_WON, r.raider(), r.victim(), EmpireLand.STAR + r.star(), day);
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------

    /**
     * A dawn's upkeep for the awake empires, before their turns: income, memories of each other fade and their opinions
     * are written again, raids left from yesterday are settled by strength (those a player watched were settled then),
     * wars end and their winners take ground ({@link EmpirePolitics#wars}, {@link EmpireLand#wars}).
     *
     * @param owners planet id to the empire that runs its post
     */
    public static List<EmpirePolitics.Event> dawn(World w, Set<String> awake, Map<String, String> owners, long day) {
        return dawn(w, awake, owners, day, true);
    }

    /** As above; {@code upkeep} false for a missed dawn made up at once, which settles raids and wars but adds no income and fades nothing. */
    public static List<EmpirePolitics.Event> dawn(World w, Set<String> awake, Map<String, String> owners, long day, boolean upkeep) {
        List<EmpirePolitics.Event> out = new ArrayList<>();
        Map<String, Empire> all = new TreeMap<>();
        w.realms.forEach((id, r) -> all.put(id, r.empire()));
        all.putAll(w.core);
        if (upkeep) for (String id : awake) {
            if (!w.realms.containsKey(id)) continue;
            w.treasury.put(id, Means.grown(w.treasury(id), w.starsOf(id).size(), w.pacts.getOrDefault(id, 0)));
        }
        // Raids made before today, nobody saw fought.
        for (Raid r : List.copyOf(w.raids)) {
            if (r.day() >= day || EmpireMind.town(r.victim())) continue;
            if (!w.realms.containsKey(r.raider()) || !w.realms.containsKey(r.victim())) { w.raids.remove(r); continue; }
            boolean won = wins(strength(w, r.raider()), strength(w, r.victim()), w.seed * 31 + (r.raider().hashCode() * 31L + r.victim().hashCode()) * 1_000_003L + r.star() * 7919L + r.day() * 131L + day);
            out.add(settleRaid(w, r, won, day));
        }
        // What awake empires remember of each other fades, and opinions follow.
        Set<String> pairs = new LinkedHashSet<>();
        for (String key : List.copyOf(w.minds.keySet())) {
            int gt = key.indexOf('>');
            String who = key.substring(0, gt), of = key.substring(gt + 1);
            if (!awake.contains(who) && !awake.contains(of)) continue;
            Empire e = w.empire(who);
            if (e == null || w.empire(of) == null) { w.minds.remove(key); continue; }
            if (upkeep) Memories.fade(w.minds.get(key).memories, k -> DeedKind.row(k, e.trait()), true, Set.of());
            pairs.add(EmpirePolitics.pair(who, of));
        }
        // Spore's shared enemies come and go with the towns' bands, for every awake pair that has met.
        for (String a : awake) for (var x : w.ledger.relationsOf(Empire.side(a)).entrySet())
            if (x.getKey().is(Empire.SIDE) && w.realms.containsKey(Empire.idOf(x.getKey()))) pairs.add(EmpirePolitics.pair(a, Empire.idOf(x.getKey())));
        for (String p : pairs) {
            int bar = p.indexOf('|');
            String a = p.substring(0, bar), b = p.substring(bar + 1);
            if (w.realms.containsKey(a) && w.realms.containsKey(b)) sync(w, a, b);
        }
        List<EmpirePolitics.Event> wars = EmpirePolitics.wars(w.ledger, all, owners, awake, id -> strength(w, id), day, w.seed, w.now, w.dayTicks);
        w.touched();
        for (EmpirePolitics.Event ev : wars) if (ev.kind() == EmpirePolitics.Kind.PEACE) peace(w, ev.a(), ev.b(), day);
        out.addAll(wars);
        out.addAll(EmpireLand.wars(w.galaxy, w.realms, w.land, w.ledger, awake, id -> strength(w, id), day, w.seed, w.now, w.dayTicks));
        w.touched();
        // Ground taken in war is no colony of anyone's any more.
        for (EmpirePolitics.Event ev : out) if (ev.kind() == EmpirePolitics.Kind.STAR_TAKEN) w.raw.remove(Integer.parseInt(ev.planet().substring(1)));
        w.raw.removeIf(a -> !w.realms.containsKey(w.land.get(a)));
        return out;
    }

    /** Peace between two empires wipes what each remembers of the other, as at peace with a town, leaving the war. */
    static void peace(World w, String a, String b, long day) {
        for (String[] x : new String[][]{{a, b}, {b, a}}) {
            Empire e = w.empire(x[0]);
            if (e == null) continue;
            Memories.peace(bond(w, x[0], x[1]).memories, EmpireDeeds.WAS_AT_WAR, DeedKind.row(EmpireDeeds.WAS_AT_WAR, e.trait()), day,
                    fixed(w, x[0], x[1]), EmpirePolitics.AFTER_WAR);
        }
        sync(w, a, b);
    }

    /** Memories of an empire that is gone are dropped. */
    public static void forget(World w, String id) {
        w.minds.keySet().removeIf(k -> k.startsWith(id + ">") || k.endsWith(">" + id));
        w.treasury.remove(id);
        w.means.remove(id);
        w.raids.removeIf(r -> r.raider().equals(id) || r.victim().equals(id));
    }

    /** For the map and the Ask topic: an empire's strength, means and wealth. */
    public static Map<String, Object> describe(World w, String id) {
        Map<String, Object> out = new HashMap<>();
        Means m = w.means(id);
        out.put("quirk", m.quirk().id);
        out.put("arms", m.arms());
        out.put("strength", strength(w, id));
        out.put("wealth", Means.wealth(w.treasury(id)));
        return out;
    }
}
