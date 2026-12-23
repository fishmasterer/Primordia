package dev.primordia.core;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.mind.EmpireMind;
import dev.primordia.core.voyage.mind.EmpireMind.Act;
import dev.primordia.core.voyage.mind.EmpireTurns;
import dev.primordia.core.voyage.mind.Means;
import dev.primordia.core.voyage.mind.MindWeights;
import dev.primordia.core.voyage.mind.Quirk;
import dev.primordia.core.voyage.mind.StarReach;
import dev.primordia.core.voyage.mind.TowardTown;
import dev.primordia.core.voyage.mind.TowardTown.Step;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Empires with minds (brief I): quirks and means, the scored turn, raids, what empires remember of each other. */
public final class EmpireMindTests {
    private static int passed, failed;
    private static final long DAY = 24000;

    public static void main(String[] args) {
        VoyageTests.loadTemperaments();
        quirksAndMeans();
        weights();
        inputsAndScores();
        aYearOfTurns();
        raidsAndMemories();
        towardTowns();
        speed();
        System.out.println("Empire mind tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + what); }
    }

    static Map<String, Empire> written() {
        Map<String, Empire> m = new LinkedHashMap<>();
        m.put("primordia:vashti", new Empire("the Vashti Exchange", "trader", 1, "x", "frostclove", List.of("hush", "loft"), 35, ""));
        m.put("primordia:korrund", new Empire("the Korrund Ascendancy", "warlike", 2, "x", "skyanise", List.of("scald", "brumal"), 125, ""));
        m.put("primordia:lumen", new Empire("the Lumen Choir", "devout", 3, "x", "glowmace", List.of("selke"), 215, ""));
        m.put("primordia:tessellate", new Empire("the Tessellate", "builder", 4, "x", "emberpepper", List.of("verdance"), 305, ""));
        m.put("primordia:gloam", new Empire("the Gloam", "hoarder", 5, "x", "", List.of(), 0, ""));
        return m;
    }

    static EmpireTurns.World world(Galaxy g, Map<String, EmpireGen.Realm> realms, long seed) {
        return new EmpireTurns.World(g, realms, EmpireLand.start(realms), new TreeSet<>(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>(),
                new ArrayList<>(), new RelationLedger(), seed);
    }

    // ---- quirks and means -------------------------------------------------------------------------------------

    static void quirksAndMeans() {
        Map<Quirk, Integer> n = new EnumMap<>(Quirk.class);
        for (int i = 0; i < 2000; i++) n.merge(Quirk.roll(42, "primordia:realm_" + i), 1, Integer::sum);
        check("about a quarter of empires have each quirk: " + n, n.size() == 4 && n.values().stream().allMatch(c -> c > 400 && c < 600));
        check("the same seed, the same quirk", Quirk.roll(7, "x") == Quirk.roll(7, "x"));
        check("stingy gifts count less and its jobs pay less, generous the reverse",
                Quirk.STINGY.gifts == 0.75 && Quirk.STINGY.acceptance == 1.25 && Quirk.STINGY.jobPay == 0.8
                        && Quirk.GENEROUS.gifts == 1.25 && Quirk.GENEROUS.acceptance == 0.75 && Quirk.GENEROUS.jobPay == 1.2 && Quirk.GENEROUS.allyGifts == 2);
        int sick = 0;
        for (long d = 0; d < 6000; d++) if (Quirk.ACCIDENT_PRONE.sickToday(3, "e", d)) sick++;
        check("an accident-prone empire's world falls sick about every six days (" + sick + " in 6000)", sick > 850 && sick < 1150);
        check("nobody else's does, and a cure is worth half again", !Quirk.NONE.sickToday(3, "e", 0) && Quirk.ACCIDENT_PRONE.cures == 1.5);
        boolean armsOk = true, fightersArmed = true;
        for (int i = 0; i < 500; i++) {
            Means m = Means.of(9, "id" + i, dev.primordia.core.voyage.Temperament.of(i % 2 == 0 ? "warlike" : "trader"));
            armsOk &= m.arms() >= 1 && m.arms() <= 5 && m.sueSum() > 0 && m.sueChance() > 0 && m.sueChance() < 1 && m.turretHealth() > m.turretDamage();
            if (i % 2 == 0) fightersArmed &= m.arms() >= 2;
        }
        check("arms are 1 to 5, and the rest follows", armsOk);
        check("a temperament that fights is never at the lowest arms", fightersArmed);
        check("strength grows with stars, arms and allies", Means.strength(3, 2, 0) < Means.strength(4, 2, 0) && Means.strength(3, 2, 0) < Means.strength(3, 3, 0)
                && Means.strength(3, 2, 0) < Means.strength(3, 2, 1) && Means.strength(0, 0, 0) == 1);
        check("a treasury grows with stars and pacts and stops at its most", Means.grown(10, 3, 2) == 10 + 3 * Means.PER_STAR + 2 * Means.PER_PACT
                && Means.grown(Means.TREASURY_MAX, 10, 10) == Means.TREASURY_MAX);
        check("wealth is told as a word", Means.wealth(0).equals("poor") && Means.wealth(5000).equals("vast"));
    }

    // ---- weights ----------------------------------------------------------------------------------------------

    static void weights() {
        MindWeights d = MindWeights.of("scholar"), w = MindWeights.of("warlike");
        List<String> problems = new ArrayList<>();
        MindWeights.REGISTRY.all().forEach((id, m) -> m.problems(id.equals(MindWeights.DEFAULT_ID), p -> problems.add(id + ": " + p)));
        check("every mind file is sound " + problems, problems.isEmpty());
        check("every common temperament takes a turn one dawn in two to one in four", dev.primordia.core.voyage.Temperament.REGISTRY.all().entrySet().stream()
                .filter(e -> e.getValue().common()).allMatch(e -> MindWeights.of(e.getKey()).turnChance() >= 0.25 && MindWeights.of(e.getKey()).turnChance() <= 0.5));
        check("a temperament's file replaces the acts it names and keeps the rest", w.row(Act.RAID, 0).base() > d.row(Act.RAID, 0).base()
                && w.row(Act.SETTLE, 1).equals(d.row(Act.SETTLE, 1)) && w.cost(Act.SETTLE) == d.cost(Act.SETTLE));
        check("three tiers by size", MindWeights.tier(1) == 0 && MindWeights.tier(MindWeights.MIDDLE) == 1 && MindWeights.tier(MindWeights.LARGE) == 2);
        // Each input moves its act's score the way the brief says.
        MindWeights.Row settle = d.row(Act.SETTLE, 0), raid = d.row(Act.RAID, 0), ally = d.row(Act.ALLY, 0), war = d.row(Act.WAR, 0), dev = d.row(Act.DEVELOP, 0);
        check("settling: near its own stars up, near enemies down", settle.own() > 0 && settle.enemies() < 0);
        check("settling slows as it grows", d.row(Act.SETTLE, 2).base() < settle.base());
        check("developing a raw colony comes before settling another", dev.base() > settle.base() + settle.own());
        check("raids: at war, low opinion and enemies about up; an ally's never", raid.atWar() > 0 && raid.opinion() < 0 && raid.enemies() > 0 && raid.ally() < -3);
        check("alliance: opinion up, war and an alliance already down", ally.opinion() > 0 && ally.atWar() < 0 && ally.ally() < 0);
        check("war: opinion down, at war already or allied down", war.opinion() < 0 && war.atWar() < 0 && war.ally() < 0);
        check("envoys lean toward alliance, warlike toward war", MindWeights.of("envoy").row(Act.ALLY, 0).base() > ally.base() && w.row(Act.WAR, 0).base() > war.base());
    }

    // ---- inputs and scores ------------------------------------------------------------------------------------

    static void inputsAndScores() {
        Galaxy g = Galaxy.generate(5, 300);
        var realms = EmpireGen.generate(g, 5, written());
        EmpireTurns.World w = world(g, realms, 5);
        String a = "primordia:vashti";
        int home = realms.get(a).home();
        int[] near = StarReach.near(g, home);
        check("a home star has neighbours within reach", near.length > 0);
        check("reach is the same both ways", java.util.Arrays.stream(near).allMatch(n -> java.util.Arrays.stream(StarReach.near(g, n)).anyMatch(x -> x == home)));
        int free = java.util.Arrays.stream(near).filter(s -> w.land.get(s) == null && EmpireMind.settleable(g, s)).findFirst().orElse(-1);
        if (free >= 0) {
            var x = EmpireMind.inputs(w, a, free, 1, 1);
            check("a free star by home has its own share", x.own() > 0 && x.player() == 0 && x.opinion() == 0);
            w.land.put(free, EmpireLand.TOWN + new java.util.UUID(1, 2));
            w.touched();
            var y = EmpireMind.inputs(w, a, free, 1, 1);
            check("a town's star is the player's", y.player() == 1);
            w.closed = Set.of();
            var dec = EmpireMind.decide(w, a, MindWeights.of("trader"), 5, 1);
            check("a shielded town's star is never acted on", dec.choice().map(c -> c.star() != free).orElse(true));
            w.land.remove(free);
            w.touched();
            w.playerAt = Set.of(free);
            boolean settledThere = false;
            for (long day = 1; day < 40; day++) settledThere |= EmpireMind.decide(w, a, MindWeights.of("trader"), 5, day).choice().map(c -> c.act() == Act.SETTLE && c.star() == free).orElse(false);
            check("nobody settles the star a player is at", !settledThere);
            w.playerAt = Set.of();
        }
        // Opinion moves the scores of alliance and war, and an aggressive neighbour's star makes it give up.
        var xl = new EmpireMind.Inputs(0, 0, 0.5, 0, 0, 0, 0, 0.8, 0.2, 0.2);
        var xh = new EmpireMind.Inputs(0, 0, 0.5, 0, 0, 0, 0, -0.8, 0.2, 0.2);
        MindWeights d = MindWeights.of("scholar");
        check("high opinion favours alliance, low favours war", EmpireMind.score(Act.ALLY, d, 0, xl) > EmpireMind.score(Act.ALLY, d, 0, xh)
                && EmpireMind.score(Act.WAR, d, 0, xh) > EmpireMind.score(Act.WAR, d, 0, xl));
        // Two empires side by side, the other warlike: whatever this one would do toward it, it gives up instead.
        String fighter = realms.keySet().stream().filter(id -> realms.get(id).empire().temperament().fights() && !id.equals(a)).findFirst().orElseThrow();
        EmpireTurns.World two = world(g, realms, 5);
        two.treasury.put(a, 30L); // enough to raid, nothing to settle with
        int theirs = near.length > 0 ? near[0] : home;
        two.land.put(theirs, fighter);
        two.ledger.restore(Empire.side(a), Empire.side(fighter), new Relation(-80, Stance.WAR, 1, 0, 0));
        two.touched();
        boolean gaveUp = false, actedOnFighter = false;
        for (long day = 1; day < 60; day++) {
            var dec = EmpireMind.decide(two, a, MindWeights.of("scholar"), 5, day);
            gaveUp |= dec.gaveUp();
            actedOnFighter |= dec.choice().map(c -> fighter.equals(c.target())).orElse(false);
        }
        check("an aggressive neighbour is left alone: the turn is given up", gaveUp && !actedOnFighter);
    }

    // ---- a year ----------------------------------------------------------------------------------------------

    record Year(Map<Integer, String> land, List<EmpirePolitics.Event> events, Set<Act> acts) {}

    static Year year(long seed, int empires) {
        Galaxy g = Galaxy.generate(seed, empires * EmpireGen.STARS_EACH);
        var realms = EmpireGen.generate(g, seed, written());
        EmpireTurns.World w = world(g, realms, seed);
        // A town has colonies at two free stars in the middle of things.
        Set<Integer> colonies = new TreeSet<>();
        for (var r : realms.values()) for (int n : StarReach.near(g, r.home()))
            if (colonies.size() < 2 && w.land.get(n) == null && EmpireMind.settleable(g, n)) colonies.add(n);
        w.closed = colonies;
        Map<String, String> posts = new TreeMap<>();
        realms.forEach((id, r) -> r.empire().posts().forEach(p -> posts.put(p, id)));
        List<EmpirePolitics.Event> events = new ArrayList<>();
        Set<Act> acts = EnumSet.noneOf(Act.class);
        Set<String> awake = realms.keySet();
        for (long day = 1; day <= 360; day++) {
            w.now = day * DAY;
            events.addAll(EmpireTurns.dawn(w, awake, posts, day));
            for (String id : EmpireTurns.queue(w, awake, day)) {
                var t = EmpireTurns.turn(w, id, day);
                t.decision().choice().ifPresent(c -> acts.add(c.act()));
                events.addAll(t.events());
            }
        }
        for (int c : colonies) if (w.land.containsKey(c)) acts.clear(); // marks a failure below
        return new Year(new TreeMap<>(w.land), events, acts);
    }

    static void aYearOfTurns() {
        Year y = year(11, 20);
        check("a year of turns for 20 empires is the same twice", y.equals(year(11, 20)));
        check("no empire holds a town's colony star, and every act is done at least once: " + y.acts, y.acts.equals(EnumSet.allOf(Act.class)));
        Map<EmpirePolitics.Kind, Integer> kinds = new EnumMap<>(EmpirePolitics.Kind.class);
        y.events.forEach(e -> kinds.merge(e.kind(), 1, Integer::sum));
        check("a year has settling, developing, raids, wars and alliances: " + kinds, kinds.getOrDefault(EmpirePolitics.Kind.STAR_SETTLED, 0) > 10
                && kinds.getOrDefault(EmpirePolitics.Kind.DEVELOPED, 0) > 5 && kinds.getOrDefault(EmpirePolitics.Kind.RAID, 0) > 0
                && kinds.getOrDefault(EmpirePolitics.Kind.WAR, 0) > 0 && kinds.getOrDefault(EmpirePolitics.Kind.ALLIANCE, 0) > 0);
        int most = y.land.values().stream().collect(java.util.stream.Collectors.groupingBy(h -> h, java.util.stream.Collectors.counting())).values().stream().mapToInt(Long::intValue).max().orElse(0);
        check("no runaway empire (" + most + ")", most <= EmpireLand.HELD_MAX);
        // With nobody awake, the galaxy stands still.
        Galaxy g = Galaxy.generate(3, 300);
        var realms = EmpireGen.generate(g, 3, written());
        EmpireTurns.World w = world(g, realms, 3);
        Map<Integer, String> before = new TreeMap<>(w.land);
        for (long day = 1; day <= 60; day++) {
            w.now = day * DAY;
            EmpireTurns.dawn(w, Set.of(), new TreeMap<>(), day);
            check("nobody takes a turn with nobody awake", EmpireTurns.queue(w, Set.of(), day).isEmpty());
        }
        check("with nobody near, the galaxy stands still", before.equals(w.land) && w.treasury.isEmpty());
        Set<String> near = EmpireTurns.awake(w, List.of(realms.get("primordia:vashti").home()));
        check("only empires within reach of a player wake (" + near.size() + " of " + realms.size() + ")", near.contains("primordia:vashti") && near.size() < realms.size());
    }

    // ---- toward towns (I2) ------------------------------------------------------------------------------------

    static void towardTowns() {
        Empire warlike = written().get("primordia:korrund"), trader = written().get("primordia:vashti"), gloam = written().get("primordia:gloam");
        int line = warlike.temperament().declaresAt();
        // Not met: a first word, once, then nothing until they meet.
        check("not met: the alliance act welcomes", TowardTown.step(trader, Act.ALLY, false, false, Stance.NEUTRAL, 0, false, -1) == Step.WELCOME);
        check("not met: the war act warns", TowardTown.step(warlike, Act.WAR, false, false, Stance.NEUTRAL, 0, false, -1) == Step.WARNING);
        check("not met: no raid as a first act", TowardTown.step(warlike, Act.RAID, false, false, Stance.WAR, -90, false, 3) == Step.NOTHING);
        check("not met, first word given: nothing more", TowardTown.step(trader, Act.ALLY, false, true, Stance.NEUTRAL, 0, false, -1) == Step.NOTHING
                && TowardTown.step(warlike, Act.WAR, false, true, Stance.NEUTRAL, -90, false, 5) == Step.NOTHING);
        // Met: an offer over the curve's half, a friendly call under it.
        check("met and liked: an alliance offer", TowardTown.step(trader, Act.ALLY, true, true, Stance.NEUTRAL, 40, false, -1) == Step.OFFER);
        check("met and only liked a little: a friendly call", TowardTown.step(trader, Act.ALLY, true, true, Stance.NEUTRAL, 20, false, -1) == Step.FRIENDLY);
        check("no offer to an ally or an enemy", TowardTown.step(trader, Act.ALLY, true, true, Stance.ALLIED, 90, false, -1) == Step.NOTHING
                && TowardTown.step(trader, Act.ALLY, true, true, Stance.WAR, 90, false, -1) == Step.NOTHING);
        // The war act: tribute once above the line; war at or under it, only after a warning or the demand.
        check("above the war line: tribute is demanded", TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line + 1, false, -1) == Step.DEMAND);
        check("tribute is demanded once", TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line + 1, true, 0) == Step.NOTHING);
        check("at the war line, unwarned: a warning first", TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line, false, -1) == Step.WARNING);
        check("at the war line, warned today: not yet", TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line, false, 0) == Step.NOTHING);
        check("at the war line, warned or demanded on an earlier day: war", TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line, false, 1) == Step.DECLARE
                && TowardTown.step(warlike, Act.WAR, true, true, Stance.NEUTRAL, line - 30, true, 4) == Step.DECLARE);
        check("a raid only at war", TowardTown.step(warlike, Act.RAID, true, true, Stance.WAR, -60, false, 3) == Step.RAID
                && TowardTown.step(warlike, Act.RAID, true, true, Stance.NEUTRAL, -60, false, 3) == Step.NOTHING);
        check("the Gloam keep their fixed ways", TowardTown.step(gloam, Act.WAR, true, true, Stance.NEUTRAL, -100, true, 9) == Step.NOTHING);

        // In the turn: a town's colony star that no empire holds is the town's; what can be done there follows the stance.
        Galaxy g = Galaxy.generate(5, 300);
        var realms = EmpireGen.generate(g, 5, written());
        EmpireTurns.World w = world(g, realms, 5);
        String a = "primordia:korrund";
        int free = java.util.Arrays.stream(StarReach.near(g, realms.get(a).home())).filter(x -> w.land.get(x) == null).findFirst().orElse(-1);
        String town = EmpireLand.TOWN + new java.util.UUID(3, 4);
        w.townAt = Map.of(free, town);
        w.closed = Set.of(free);
        check("a colony star no empire holds is the town's", town.equals(w.holder(free)));
        check("a shielded town: nothing", EmpireMind.decide(w, a, MindWeights.of("warlike"), 5, 1).choice().map(c -> !town.equals(c.target())).orElse(true));
        w.towns = (e, t) -> true;
        java.util.function.Supplier<Set<Act>> toward = () -> {
            Set<Act> out = EnumSet.noneOf(Act.class);
            for (long day = 1; day < 200; day++)
                EmpireMind.decide(w, a, MindWeights.of("warlike"), 5, day).choice().filter(c -> town.equals(c.target())).ifPresent(c -> out.add(c.act()));
            return out;
        };
        w.treasury.put(a, 2000L);
        w.ledger.restore(Empire.side(a), EmpireTurns.side(town), new Relation(-50, Stance.NEUTRAL, 1, 0, 0));
        w.touched();
        Set<Act> atPeace = toward.get();
        check("at peace with an open town: friendly or hostile, never a raid (" + atPeace + ")", !atPeace.isEmpty() && !atPeace.contains(Act.RAID) && !atPeace.contains(Act.SETTLE));
        w.ledger.restore(Empire.side(a), EmpireTurns.side(town), new Relation(-80, Stance.WAR, 1, 0, 0));
        w.touched();
        Set<Act> atWar = toward.get();
        check("at war with an open town: only raids (" + atWar + ")", atWar.equals(EnumSet.of(Act.RAID)));
        var turn = EmpireTurns.turn(w, a, 3);
        check("a turn toward a town is left to the game", turn.events().isEmpty() || turn.decision().choice().map(c -> !town.equals(c.target())).orElse(true));
        check("nobody settles a town's colony star", !w.land.containsKey(free));
    }

    // ---- raids and memories -----------------------------------------------------------------------------------

    static void raidsAndMemories() {
        int wins = 0;
        for (long s = 0; s < 20000; s++) if (EmpireTurns.wins(30, 10, s * 7919)) wins++;
        check("strength decides raids nobody sees in proportion (" + wins + " of 20000 at 3 to 1)", wins > 14500 && wins < 15500);
        Galaxy g = Galaxy.generate(5, 300);
        var realms = EmpireGen.generate(g, 5, written());
        EmpireTurns.World w = world(g, realms, 5);
        String a = "primordia:vashti", b = "primordia:tessellate";
        int star = realms.get(b).stars().get(realms.get(b).stars().size() - 1);
        var ev = EmpireTurns.raid(w, a, b, star, 4);
        check("a raid declares war", w.ledger.stance(Empire.side(a), Empire.side(b)) == Stance.WAR && ev.stream().anyMatch(e -> e.kind() == EmpirePolitics.Kind.WAR));
        double grudge = EmpireTurns.bond(w, b, a).memories.get(dev.primordia.core.voyage.EmpireDeeds.RAIDED).value();
        check("and leaves the victim a grudge of 20 (" + grudge + ")", grudge == -20);
        check("it waits for the next dawn", w.raids.size() == 1);
        w.now = 5 * DAY;
        var out = EmpireTurns.dawn(w, Set.of(a, b), new TreeMap<>(), 5);
        check("which settles it by strength", w.raids.isEmpty() && out.stream().anyMatch(e -> e.kind() == EmpirePolitics.Kind.RAID_WON || e.kind() == EmpirePolitics.Kind.RAID_HELD));
        // A won raid leaves the world raw, and the raider richer.
        EmpireTurns.World x = world(g, realms, 5);
        long had = x.treasury(a);
        var won = EmpireTurns.settleRaid(x, new EmpireTurns.Raid(a, b, star, 1), true, 2);
        check("a won raid leaves the world raw and loots the victim", won.kind() == EmpirePolitics.Kind.RAID_WON && x.raw(star) && x.treasury(a) > had);
        // Be nasty has its cap, as every memory.
        EmpireTurns.World y = world(g, realms, 5);
        for (int i = 0; i < 40; i++) EmpireTurns.feel(y, a, b, dev.primordia.core.voyage.EmpireDeeds.BE_NASTY, i);
        double nasty = EmpireTurns.bond(y, a, b).memories.get(dev.primordia.core.voyage.EmpireDeeds.BE_NASTY).value();
        check("nastiness between empires is capped (" + nasty + ")", nasty >= dev.primordia.core.faction.DeedKind.row(dev.primordia.core.voyage.EmpireDeeds.BE_NASTY, "trader").min());
        // Allies share enemies: one friendly to a town, the other hating it, think 50 less of each other while it holds.
        int plain = EmpireTurns.fixed(y, a, b);
        y.townMeters = Map.of("town:t", Map.of(a, 90, b, -80));
        check("allies share enemies: a flat -50 while it holds", EmpireTurns.fixed(y, a, b) == plain + EmpireTurns.SHARED_ENEMY && EmpireTurns.sharesEnemy(y, b, a));
        EmpireTurns.bond(y, a, b).memories.put(dev.primordia.core.voyage.EmpireDeeds.WAS_AT_WAR, new dev.primordia.core.faction.Memory(dev.primordia.core.voyage.EmpireDeeds.WAS_AT_WAR, -5, 1));
        check("a truce: while the last war is remembered, a shared enemy can't put them back under a war line (" + EmpireTurns.opinion(y, a, b) + ")",
                EmpireTurns.opinion(y, a, b) >= EmpirePolitics.AFTER_WAR);
        y.townMeters = Map.of("town:t", Map.of(a, 90, b, 10));
        check("and gone when it doesn't", EmpireTurns.fixed(y, a, b) == plain);
        // An old pair's meter comes in as memories, so nothing changes the day a world updates.
        EmpireTurns.World z = world(g, realms, 5);
        z.ledger.restore(Empire.side(a), Empire.side(b), new Relation(37, Stance.NEUTRAL, 0, 0, 0));
        EmpireTurns.sync(z, a, b);
        check("an old pair keeps its meter (" + z.ledger.meter(Empire.side(a), Empire.side(b)) + ")", z.ledger.meter(Empire.side(a), Empire.side(b)) == 37);
        // Be nice lifts a pair into alliance once the curve is over one half.
        EmpireTurns.World n = world(g, realms, 5);
        n.ledger.restore(Empire.side(a), Empire.side(b), new Relation(40, Stance.NEUTRAL, 0, 0, 0));
        n.now = 10 * DAY;
        var nice = EmpireTurns.toward(n, a, b, true, 10);
        check("kindness between friendly empires ends in alliance", n.ledger.stance(Empire.side(a), Empire.side(b)) == Stance.ALLIED
                && nice.stream().anyMatch(e -> e.kind() == EmpirePolitics.Kind.ALLIANCE));
        EmpireTurns.World m = world(g, realms, 5);
        m.ledger.restore(Empire.side("primordia:korrund"), Empire.side(b), new Relation(-40, Stance.NEUTRAL, 0, 0, 0));
        m.now = 10 * DAY;
        var mean = EmpireTurns.toward(m, "primordia:korrund", b, false, 10);
        check("nastiness from a warlike empire under its war line ends in war", m.ledger.stance(Empire.side("primordia:korrund"), Empire.side(b)) == Stance.WAR
                && mean.stream().anyMatch(e -> e.kind() == EmpirePolitics.Kind.WAR));
        check("the alliance curve is over one half past 25", EmpireMind.allianceCurve(26) > 0.5 && EmpireMind.allianceCurve(24) < 0.5 && EmpireMind.allianceCurve(0) == 0);
    }

    // ---- speed -----------------------------------------------------------------------------------------------

    static void speed() {
        Galaxy g = Galaxy.generate(21, 60 * EmpireGen.STARS_EACH);
        var realms = EmpireGen.generate(g, 21, written());
        EmpireTurns.World w = world(g, realms, 21);
        Set<String> awake = realms.keySet();
        // Warm up, then time every empire's turn in one dawn.
        for (long day = 1; day <= 60; day++) {
            w.now = day * DAY;
            EmpireTurns.dawn(w, awake, new TreeMap<>(), day);
            for (String id : EmpireTurns.queue(w, awake, day)) EmpireTurns.turn(w, id, day);
        }
        long best = Long.MAX_VALUE;
        for (int run = 0; run < 15; run++) {
            long t0 = System.nanoTime();
            for (String id : awake) EmpireMind.decide(w, id, MindWeights.of(realms.get(id).empire().trait()), 21, 100 + run);
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.println("Every empire's turn at " + realms.size() + " empires: " + best / 1000 + " us");
        check("every empire's turn at " + realms.size() + " empires costs under 1 ms in all (" + best / 1000 + " µs)", realms.size() >= 55 && best < 1_000_000);
    }
}
