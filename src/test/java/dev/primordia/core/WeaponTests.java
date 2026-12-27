package dev.primordia.core;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.weapon.Armoury;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Material;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Kind;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.core.weapon.WeaponBook.Bar;
import dev.primordia.core.weapon.WeaponStats;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for weapons made of pieces (docs/weapon-parts.md). Run with {@code ./gradlew weaponTests}. */
public final class WeaponTests {
    private static int passed, failed;
    private static final Design TIDE = new Design(Piece.TWIN_SICKLE, Piece.RIDGE_CUFF, Piece.LONG_BONE, Piece.WEIGHT_SPUR);
    private static final Design IRON = new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.STOUT_BONE, Piece.THORN_SPUR);
    /** More attack than any cap lets through. */
    private static final double STRONG = 100;

    public static void main(String[] args) {
        pieces();
        codes();
        stats();
        balance();
        quality();
        learning();
        making();
        wearing();
        prizes();
        spoils();
        limits();
        looks();
        System.out.println("Weapon tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void pieces() {
        for (Slot s : Slot.values()) for (int t = 1; t <= 4; t++) {
            int tier = t;
            check(Piece.of(s).stream().filter(p -> p.tier == tier).count() == (s == Slot.BLADE ? 3 : 2), s + " of tier " + t);
        }
        for (Kind k : Kind.values()) check(Piece.blades(k).stream().map(p -> p.tier).toList().equals(List.of(1, 2, 3, 4)), k + " has a blade of each tier");
        check(WeaponBook.EMPTY.known().size() == 9, "nine pieces are known from the start");
    }

    private static void codes() {
        Design d = TIDE.withSize(Slot.BLADE, 97).withSize(Slot.SPUR, 200);
        check(Design.parse(d.code()).equals(Optional.of(d)), "a design reads back: " + d.code());
        check(d.spurSize() == Design.MAX_SIZE, "a size stays in bounds");
        for (String bad : List.of("", "x", "hooked_rake.100/plain_cuff.100/forearm.100", "plain_cuff.100/hooked_rake.100/forearm.100/no_spur.100",
                "hooked_rake.100/plain_cuff.100/forearm.100/new_spur.100", "hooked_rake.1e9/plain_cuff.100/forearm.100/no_spur.100", "hooked_rake/plain_cuff/forearm/no_spur"))
            check(Design.parse(bad).isEmpty(), "not a design: " + bad);
        check(IRON.title().equals("Iron long hook"), IRON.title());
    }

    /** The numbers the design was agreed on. */
    private static void stats() {
        near(WeaponStats.of(Design.FIRST, Quality.PLAIN), 1.888, 0, 8.5, .35);
        near(WeaponStats.of(TIDE, Quality.PLAIN), 1.695, .6, 9.7, .41);
        near(WeaponStats.of(new Design(Piece.LANCE_SPINE, Piece.CROSS_SPURS, Piece.LONG_BONE, Piece.WEIGHT_SPUR), Quality.PLAIN), 1.697, .6, 9.0, .36);
        near(WeaponStats.of(new Design(Piece.MAUL_FIST, Piece.PLATE_FIST, Piece.STOUT_BONE, Piece.NO_SPUR), Quality.PLAIN), 1.734, 0, 9.7, .36);
        WeaponStats tide = WeaponStats.of(TIDE, Quality.PLAIN);
        heldBetweenPlayers();
        check(tide.blow(0) > 1 && tide.blow(0) < 1.3, "a weak body stays weak: " + tide.blow(0));
    }

    /** Another player never meets more than a tier II weapon: not in a blow, a second, reach or how soon the wearer dodges. */
    private static void heldBetweenPlayers() {
        check(TIDE.heldTo(2).equals(new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.SLIM_BONE, Piece.DISC_SPUR)), "held to tier II: " + TIDE.heldTo(2).code());
        check(IRON.heldTo(2) == IRON, "tier II stays as it is");
        for (Piece b : Piece.of(Slot.BLADE)) for (Piece k : Piece.of(Slot.KNUCKLE)) for (Piece o : Piece.of(Slot.BONE)) for (Piece s : Piece.of(Slot.SPUR)) {
            Weapon w = new Weapon(new UUID(0, 1), new Design(b, k, o, s), Quality.LEGENDARY, "", false, Optional.empty());
            WeaponStats is = w.stats(), held = w.heldStats();
            for (double raw : new double[]{0, 3, STRONG}) {
                double share = is.playerShare(raw, held), blow = is.blow(raw) * share;
                if (w.design().topTier() <= 2 && share != 1) check(false, "tier II counts in full: " + w.design().code());
                if (share <= 0 || share > 1 || blow > held.blow(raw) + 1e-9 || blow * is.rate() > held.blow(raw) * held.rate() + 1e-9) check(false, "held: " + w.design().code() + " " + share);
            }
            double bite = is.companionPlayerShare(held);
            if (held.tier() > 2 || held.kind() != is.kind() || bite > 1 || is.companionDamage() * bite > held.companionDamage() + 1e-9) check(false, "a companion's: " + w.design().code());
        }
    }

    private static void near(WeaponStats s, double rate, double reach, double blow, double dodge) {
        check(Math.abs(s.rate() - rate) < .002 && Math.abs(s.reach() - reach) < 1e-9 && Math.abs(s.blow(STRONG) - blow) < .06 && Math.abs(s.dodgeAfter() - dodge) < .006,
                s + " blow " + s.blow(STRONG) + " dodge " + s.dodgeAfter());
    }

    /** Every combination: no weapon is best at everything, each tier beats the last, and none runs away from a bare body. */
    private static void balance() {
        record One(Design d, WeaponStats s, double dps) {}
        List<One> all = new ArrayList<>();
        for (Piece b : Piece.of(Slot.BLADE)) for (Piece k : Piece.of(Slot.KNUCKLE)) for (Piece o : Piece.of(Slot.BONE)) for (Piece s : Piece.of(Slot.SPUR)) {
            Design d = new Design(b, k, o, s);
            WeaponStats w = WeaponStats.of(d, Quality.PLAIN);
            all.add(new One(d, w, w.blow(STRONG) * w.rate()));
        }
        check(all.size() == 6144, "all combinations");
        double bare = (1 + CombatRules.BODY_ATTACK_CAP) * 2, best = all.stream().mapToDouble(One::dps).max().orElse(0), last = 0;
        check(best < bare * 1.15, "the best does " + best + " a second, a bare body " + bare);
        check(all.stream().noneMatch(o -> o.dps > best * .97 && o.s.reach() > .4 && o.s.handling() > .8), "none is best at everything");
        for (int t = 1; t <= 4; t++) {
            int tier = t;
            double[] of = all.stream().filter(o -> o.d.pieces().stream().allMatch(p -> p.tier == tier)).mapToDouble(One::dps).sorted().toArray();
            check(of[of.length / 2] > last, "tier " + t + " beats the last: " + of[of.length / 2] + " over " + last);
            last = of[of.length / 2];
        }
        for (One o : all) if (o.s.companionDamage() < .8 || o.s.companionDamage() > 1.25) check(false, "a companion's " + o.d.code() + " " + o.s.companionDamage());
    }

    private static void quality() {
        double[] odds = Quality.odds(80, TIDE.with(Piece.CROSS_SPURS)); // five over its difficulty
        check(TIDE.with(Piece.CROSS_SPURS).tier() == 3, "a tier III design");
        int[] want = {1, 10, 67, 18, 4};
        for (int i = 0; i < 4; i++) check(Math.abs(odds[i] * 100 - want[i]) < 1.5, Quality.values()[i] + " " + odds[i]);
        check(Math.abs(java.util.Arrays.stream(odds).sum() - 1) < 1e-9, "the odds add up");
        check(Quality.odds(100, Design.FIRST)[Quality.MASTERWORK.ordinal()] == 0 && Quality.odds(100, IRON)[Quality.LEGENDARY.ordinal()] == 0, "bone and iron have a best");
        int[] seen = new int[6];
        Random random = new Random(1);
        double[] iron = Quality.odds(50, IRON);
        for (int i = 0; i < 20000; i++) seen[Quality.roll(50, IRON, random).ordinal()]++;
        for (int i = 0; i < 6; i++) check(Math.abs(seen[i] / 20000.0 - iron[i]) < .015, "rolls follow the odds shown: " + Quality.values()[i]);
        check(Quality.odds(CarvingRules.FIRST_SKILL, Design.FIRST)[Quality.PLAIN.ordinal()] > .6, "a first claw is mostly plain");
    }

    private static void learning() {
        Random random = new Random(2);
        Weapon won = new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "Ash tribe", true, Optional.empty());
        WeaponBook had = WeaponBook.EMPTY.with(won);
        WeaponBook after = had.salvage(won.id(), 2, random).book();
        check(after.weapons().isEmpty() && Math.abs(after.points().get(Piece.LONG_HOOK) - CarvingRules.pointsFromSalvage(won)) < 1e-9, "its blade is learned first: " + after.points());
        check(Math.abs(CarvingRules.pointsFromSalvage(won) - 19) < .6, "a won iron weapon teaches 19: " + CarvingRules.pointsFromSalvage(won));
        check(after.skill() > had.skill() && after.stamina() == had.stamina() - 10, "it takes stamina and gives skill");
        Weapon own = new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "me", false, Optional.empty());
        check(CarvingRules.pointsFromSalvage(own) < 5, "one's own work teaches little");

        WeaponBook twice = after.with(own).rested(24000).with(won).salvage(won.id(), 2, random).book();
        check(twice.knows(Piece.LONG_HOOK) && twice.points().get(Piece.LONG_HOOK) == 25 && twice.points().getOrDefault(Piece.RIDGE_CUFF, 0.0) > 0, "what is over goes to the next: " + twice.points());

        WeaponBook book = WeaponBook.EMPTY;
        double given = 0;
        Weapon plain = new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "Ash tribe", true, Optional.empty());
        while (book.known().size() < 18 && given < 400) {
            book = book.rested(24000).with(plain).salvage(plain.id(), 2, random).book();
            given += CarvingRules.pointsFromSalvage(plain);
        }
        check(given >= 9 * 25 && given < 9 * 25 + 8, "tier II takes nine times 25: " + given);
        check(book.points().keySet().stream().allMatch(p -> p.tier == 2), "nothing of a closed tier is learned");
        WeaponBook same = book.rested(24000).with(plain).salvage(plain.id(), 2, random).book();
        check(same.points().equals(book.points()) && same.skill() > book.skill(), "with all learned there is still skill in it");
        check(book.skill() > 45 && book.skill() < 60, "and skill is about what iron asks by then: " + book.skill());
    }

    private static void making() {
        Random random = new Random(3);
        check(WeaponBook.EMPTY.canMake(Design.FIRST, 2) == Bar.NONE && WeaponBook.EMPTY.canMake(IRON, 2) == Bar.UNKNOWN_PIECE && WeaponBook.EMPTY.canMake(TIDE, 2) == Bar.TIER_CLOSED, "what can be made");
        check(CarvingRules.cost(Design.FIRST).equals(Map.of(Material.BONE, 7)) && CarvingRules.cost(IRON).equals(Map.of(Material.BONE, 3, Material.IRON, 5)), "materials");
        for (Piece p : Piece.values()) for (var e : CarvingRules.remains(Design.FIRST.with(p)).entrySet())
            check(CarvingRules.cost(Design.FIRST.with(p)).getOrDefault(e.getKey(), 0) >= e.getValue(), "taking apart never gives more than making took: " + p);
        WeaponBook b = WeaponBook.EMPTY;
        int made = 0;
        while (b.canMake(Design.FIRST, 2) == Bar.NONE) {
            var done = b.make(UUID.randomUUID(), Design.FIRST, "me", 2, random);
            check(!done.weapon().won() && done.book().weapon(done.weapon().id()).isPresent(), "it is in the book");
            b = done.book();
            made++;
        }
        check(made == 13 && b.canMake(Design.FIRST, 2) == Bar.TIRED, "stamina for so many: " + made);
        check(b.rested(24000).stamina() == CarvingRules.maxStamina(b.skill()), "a day at home gives it all back");
        check(b.canSalvage(UUID.randomUUID()) == Bar.GONE, "nothing there to take apart");
    }

    private static void wearing() {
        UUID me = UUID.randomUUID(), friend = UUID.randomUUID(), other = UUID.randomUUID();
        Weapon a = new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "me", true, Optional.empty()), c = new Weapon(UUID.randomUUID(), IRON, Quality.FINE, "me", true, Optional.empty());
        WeaponBook b = WeaponBook.EMPTY.with(a).with(c).wear(a.id(), me);
        check(b.wornBy(me).get().id().equals(a.id()) && b.canSalvage(a.id()) == Bar.WORN, "worn weapons aren't taken apart");
        b = b.wear(c.id(), me);
        check(b.wornBy(me).get().id().equals(c.id()) && b.weapon(a.id()).get().wearer().isEmpty(), "one at a time");
        b = b.wear(c.id(), friend);
        check(b.wornBy(me).isEmpty() && b.wornBy(friend).isPresent(), "on one body at a time");
        check(b.takeOff(friend).wornBy(friend).isEmpty() && b.takeOff(friend).weapons().size() == 2 && b.takeOff(me) == b, "off, and still there");
        WeaponBook mine = b;
        Armoury all = Armoury.EMPTY.with(me, x -> mine).handOver(c.id(), me, other);
        check(all.of(me).weapon(c.id()).isEmpty() && all.of(other).weapon(c.id()).filter(w -> !w.won() && w.wearer().isEmpty()).isPresent(), "handed over: gone here, there and not won there");
        check(all.handOver(c.id(), me, other) == all && all.with(me, x -> x) == all, "nothing to hand over changes nothing");
        check(c.title().equals("Fine iron long hook") && a.title().equals("Bone hooked rake"), c.title() + ", " + a.title());
        WeaponBook d = WeaponBook.EMPTY;
        for (Piece p : Piece.values()) d = d.keep(IRON.with(p));
        check(d.designs().size() == WeaponBook.MOST_DESIGNS && d.keep(IRON).designs().getLast().equals(IRON) && !d.keep(IRON).forget(IRON).designs().contains(IRON), "designs");
    }

    private static void prizes() {
        Random random = new Random(4);
        Set<Piece> known = java.util.EnumSet.copyOf(WeaponBook.EMPTY.known());
        for (Piece p : Piece.values()) if (p.tier == 2 && p != Piece.DISC_SPUR) known.add(p);
        for (int i = 0; i < 200; i++) {
            check(CarvingRules.prize(1, known, random).topTier() == 1, "a raider's is of bone");
            Design d = CarvingRules.prize(2, known, random);
            check(d.topTier() == 2 && d.spur() == Piece.DISC_SPUR, "a chief's has what is still lacking: " + d.code());
        }
    }

    /** What a battle leaves. */
    private static void spoils() {
        Random random = new Random(5);
        java.util.function.BiFunction<Integer, Integer, List<Integer>> troops = java.util.Collections::nCopies;
        check(CarvingRules.spoils(List.of(), Set.of(), random).isEmpty(), "nobody beaten, nothing won");
        for (int n : new int[]{8, 16, 40, 48, 64, 500}) check(CarvingRules.spoils(troops.apply(n, 3), Set.of(), random).size() == Math.min(6, n / 8), "one for each eight of " + n);
        int few = 0;
        for (int i = 0; i < 8000; i++) few += CarvingRules.spoils(troops.apply(12, 1), Set.of(), random).size();
        check(Math.abs(few / 8000.0 - 1.5) < .03, "the last few have their chance: " + few / 8000.0);
        int[] want = {1, 1, 2, 2, 3, 3};
        for (int t = 1; t <= 6; t++) for (var p : CarvingRules.spoils(troops.apply(48, t), Set.of(), random)) check(p.design().blade().tier == want[t - 1] && p.design().topTier() == want[t - 1], "a tier " + t + " troop's: " + p);
        for (var p : CarvingRules.spoils(troops.apply(48, 3), WeaponBook.EMPTY.known(), random)) check(!WeaponBook.EMPTY.known().containsAll(p.design().pieces()), "each teaches something");
        check(CarvingRules.spoils(troops.apply(20, 5), Set.of(), new java.util.SplittableRandom(9)).equals(CarvingRules.spoils(troops.apply(20, 5), Set.of(), new java.util.SplittableRandom(9))), "the same luck gives the same weapons");
        check(CarvingRules.openTier(false, false, WeaponBook.EMPTY.known()) == 2 && CarvingRules.openTier(true, false, Set.of()) == 3 && CarvingRules.openTier(true, true, Set.of()) == 4, "what opens when");
        check(CarvingRules.openTier(true, false, Set.of(Piece.TWIN_SPUR)) == 4 && CarvingRules.openTier(false, true, Set.of()) == 2, "what was learned stays open");
    }

    /** A damaged save, and a book with no room left. */
    private static void limits() {
        WeaponBook odd = new WeaponBook(java.util.Map.of(Piece.LONG_HOOK, Double.NaN, Piece.THORN_SPUR, 3.0), Double.NaN, Double.NaN, List.of(), List.of());
        check(odd.skill() == CarvingRules.FIRST_SKILL && odd.stamina() == CarvingRules.maxStamina(odd.skill()) && odd.points().size() == 1, "numbers that are none are put right");
        check(new WeaponBook(java.util.Map.of(), 1e9, 1e9, List.of(), List.of()).stamina() == CarvingRules.maxStamina(CarvingRules.MAX_SKILL), "and kept in bounds");
        WeaponBook full = WeaponBook.EMPTY;
        while (full.weapons().size() < WeaponBook.MOST_WEAPONS) full = full.with(new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "", true, Optional.empty()));
        check(full.canMake(Design.FIRST, 2) == Bar.FULL, "no room to make one");
        WeaponBook after = full.won(new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "", true, Optional.empty()), 2, new Random(1));
        check(after.weapons().equals(full.weapons()) && !after.points().isEmpty(), "a prize with no room teaches instead, and nothing owned goes");
    }

    /** Every piece can be drawn on an arm, and the picture knows which box is which piece's (the Shape view points at them). */
    private static void looks() {
        Genome body = WeaponSheet.body(null);
        CreatureRig rig = new CreatureRig(body, RealParts.PARTS);
        List<Design> all = new java.util.ArrayList<>();
        for (Piece p : Piece.values()) all.add(Design.FIRST.with(p));
        for (Piece bone : Piece.of(Slot.BONE)) for (Piece spur : Piece.of(Slot.SPUR)) all.add(IRON.with(bone).with(spur));
        for (Design d : all) {
            Genome shown = WeaponLook.on(body, d, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(shown, WeaponSheet.PARTS, rig, WeaponSheet.ART);
            Set<Slot> there = new java.util.HashSet<>(WeaponLook.slots(look, shown, WeaponSheet.mesh(shown, look, rig).boxes(), WeaponSheet.ART));
            Set<Slot> want = java.util.EnumSet.allOf(Slot.class);
            if (d.spur() == Piece.NO_SPUR) want.remove(Slot.SPUR);
            there.remove(null);
            check(there.equals(want), d.code() + " is drawn with " + there);
        }
        Genome shown = WeaponLook.on(body, IRON, RealParts.PARTS);
        String id = shown.parts().get(WeaponLook.arms(body, RealParts.PARTS)).partId();
        check(RealParts.PARTS.get(id).isEmpty() && WeaponSheet.PARTS.get(id).isPresent(), "a drawn weapon is no part of a body");
        check(!body.equals(shown) && WeaponLook.on(body.withParts(List.of()), IRON, RealParts.PARTS).parts().isEmpty(), "and needs arms");
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
