package dev.primordia.core;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.Strain;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.weapon.Armoury;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.GiantBone;
import dev.primordia.core.weapon.Material;
import dev.primordia.core.weapon.Dressing;
import dev.primordia.core.weapon.Material;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Kind;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.ShooterStats;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.core.weapon.WeaponBook.Bar;
import dev.primordia.core.weapon.WeaponStats;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import dev.primordia.core.weapon.Enchant;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for weapons made of pieces (docs/weapon-parts.md). Run with {@code ./gradlew weaponTests}. */
public final class WeaponTests {
    private static int passed, failed;
    private static final Design TIDE = new Design(Piece.TWIN_SICKLE, Piece.RIDGE_CUFF, Piece.LONG_BONE, Piece.WEIGHT_SPUR);
    private static final Design IRON = new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.STOUT_BONE, Piece.THORN_SPUR);
    private static final Design MACE = new Design(Piece.TAIL_MACE, Piece.RIDGE_COLLAR, Piece.STOUT_TAIL, Piece.DISC_ROOT);
    /** More attack than any cap lets through. */
    private static final double STRONG = 100;

    public static void main(String[] args) {
        pieces();
        giants();
        codes();
        stats();
        for (Family f : List.of(Family.CLAW, Family.JAW)) balance(f);
        jaws();
        tails();
        shooters();
        shared();
        quality();
        learning();
        making();
        wearing();
        prizes();
        spoils();
        orders();
        limits();
        enchants();
        looks();
        System.out.println("Weapon tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void pieces() {
        for (Family f : Family.values()) {
            for (Slot s : Slot.values()) for (int t = 1; t <= 4; t++) {
                int tier = t;
                check(Piece.of(f, s).stream().filter(p -> p.tier == tier).count() == (s == Slot.BLADE ? 3 : 2), f + " " + s + " of tier " + t);
            }
            for (Kind k : Kind.values()) check(Piece.blades(f, k).stream().map(p -> p.tier).toList().equals(List.of(1, 2, 3, 4)), f + " " + k + " has a blade of each tier");
            check(WeaponBook.EMPTY.known().stream().filter(p -> p.family == f && !p.giant()).count() == 9 && Design.first(f).family() == f, f + ": nine pieces are known from the start");
        }
    }

    /** Blades of a giant's bone (docs/giant-bone.md): everyone knows them, nobody is given one, and they are as good as what they are bound with. */
    private static void giants() {
        var random = new java.util.Random(3);
        for (Family f : Family.values()) {
            Piece g = Piece.giant(f);
            Design bone = Design.first(f).with(g), best = bone;
            for (Slot s : Slot.values()) if (s != Slot.BLADE) best = best.with(Piece.of(f, s).stream().filter(p -> p.tier == 4).findFirst().orElseThrow());
            check(WeaponBook.EMPTY.knows(g) && !Piece.of(f, Slot.BLADE).contains(g) && !Piece.blades(f, g.kind).contains(g), f + ": known, and in no list");
            check(WeaponBook.EMPTY.canMake(bone, 1) == WeaponBook.Bar.NONE && bone.tier() == 1 && best.tier() == 4 && best.topTier() == 4, f + ": a creature can make one, and it is never outgrown");
            check(CarvingRules.cost(bone).get(Material.GIANT) == 1 && CarvingRules.remains(bone).get(Material.GIANT) == 1, f + ": it costs one bone and gives it back");
            check(best.heldTo(2).tier() == 2 && best.heldTo(2).blade() == g && Design.parse(best.code()).equals(Optional.of(best)), f + ": held between players, and saved");
            for (int i = 0; i < 200; i++) if (CarvingRules.prize(f, 1, WeaponBook.EMPTY.known(), random).blade().giant()) check(false, f + ": no prize is one");
            for (Quality q : Quality.values()) for (Piece k : Piece.of(f, Slot.KNUCKLE)) for (Piece o : Piece.of(f, Slot.BONE)) for (Piece s : Piece.of(f, Slot.SPUR)) {
                Design d = new Design(g, k, o, s);
                boolean within = switch (f) {
                    case CLAW, JAW -> { WeaponStats is = WeaponStats.of(d, q); yield is.damage() * is.speed() <= 1.15 + 1e-6; }
                    case TAIL -> { TailStats is = TailStats.of(d, q); yield is.damage() * 160 / is.recharge() <= TailStats.MOST + 1e-6; }
                    case SHOOTER -> ShooterStats.of(d, q).cycle() <= .56 + 1e-3;
                };
                if (!within) check(false, "within what any other weapon does: " + d.code() + " " + q);
            }
        }
        var asleep = GiantBone.Wake.ASLEEP;
        check(!asleep.awake(0) && !asleep.after(1, 10).after(1, 20).awake(20) && asleep.after(1, 10).after(1, 20).after(1, 30).awake(30), "three good deeds wake it");
        check(asleep.after(GiantBone.KNOCKDOWN, 10).after(GiantBone.PARRY, 20).awake(20 + GiantBone.FORGETS) && !asleep.after(3, 10).awake(11 + GiantBone.FORGETS), "it sleeps again after a minute");
        for (var k : dev.primordia.core.companion.HeavyMoves.ORDER) {
            var plain = dev.primordia.core.companion.MoveRules.shape(k);
            var g = GiantBone.giant(plain);
            var boss = GiantBone.boss(plain);
            check(GiantBone.carries(k) && g.reach() > plain.reach() && g.damage() > plain.damage() && boss.damage() == plain.damage() && boss.reach() == g.reach(), k + ": a giant's, and no harder on a boss");
            if (plain.area() != dev.primordia.core.companion.MoveRules.Area.LINE)
                for (double yaw = 0; yaw < 360; yaw += 45) check(dev.primordia.core.companion.MoveRules.hits(g, k, yaw, 1.5, 0, 0, .4, .4, true), k + " goes all the way round");
        }
    }

    private static void codes() {
        Design d = TIDE.withSize(Slot.BLADE, 97).withSize(Slot.SPUR, 200);
        check(Design.parse(d.code()).equals(Optional.of(d)), "a design reads back: " + d.code());
        check(d.spurSize() == Design.MAX_SIZE, "a size stays in bounds");
        for (String bad : List.of("", "x", "hooked_rake.100/plain_cuff.100/forearm.100", "plain_cuff.100/hooked_rake.100/forearm.100/no_spur.100",
                "hooked_rake.100/plain_cuff.100/forearm.100/new_spur.100", "hooked_rake.100/plain_collar.100/forearm.100/no_spur.100", "hooked_rake.1e9/plain_cuff.100/forearm.100/no_spur.100", "hooked_rake/plain_cuff/forearm/no_spur"))
            check(Design.parse(bad).isEmpty(), "not a design: " + bad);
        check(Design.parseAll(Design.codes(List.of(IRON, MACE))).equals(List.of(IRON, MACE)) && Design.parseAll("").isEmpty() && Design.parseAll("x;" + IRON.code()).equals(List.of(IRON)), "several read back");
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
        check(tide.blow(0) > 3 && tide.blow(0) < 3.9, "a weak body stays weak: " + tide.blow(0));
    }

    /** Another player never meets more than a tier II weapon: not in a blow, a second, reach or how soon the wearer dodges. */
    private static void heldBetweenPlayers() {
        check(TIDE.heldTo(2).equals(new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.SLIM_BONE, Piece.DISC_SPUR)), "held to tier II: " + TIDE.heldTo(2).code());
        check(IRON.heldTo(2) == IRON, "tier II stays as it is");
        for (Family f : List.of(Family.CLAW, Family.JAW)) for (Piece b : Piece.of(f, Slot.BLADE)) for (Piece k : Piece.of(f, Slot.KNUCKLE)) for (Piece o : Piece.of(f, Slot.BONE)) for (Piece s : Piece.of(f, Slot.SPUR)) {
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
    private static void balance(Family f) {
        record One(Design d, WeaponStats s, double dps) {}
        List<One> all = new ArrayList<>();
        for (Piece b : Piece.of(f, Slot.BLADE)) for (Piece k : Piece.of(f, Slot.KNUCKLE)) for (Piece o : Piece.of(f, Slot.BONE)) for (Piece s : Piece.of(f, Slot.SPUR)) {
            Design d = new Design(b, k, o, s);
            WeaponStats w = WeaponStats.of(d, Quality.PLAIN);
            all.add(new One(d, w, w.blow(STRONG) * w.rate()));
        }
        check(all.size() == 6144, f + ": all combinations");
        double bare = (1 + CombatRules.BODY_ATTACK_CAP) * 2, best = all.stream().mapToDouble(One::dps).max().orElse(0), last = 0;
        check(best < bare * 1.15, f + ": the best does " + best + " a second, a bare body " + bare);
        check(all.stream().noneMatch(o -> o.dps > best * .97 && o.s.reach() > .4 && o.s.handling() > .8), "none is best at everything");
        for (int t = 1; t <= 4; t++) {
            int tier = t;
            double[] of = all.stream().filter(o -> o.d.pieces().stream().allMatch(p -> p.tier == tier)).mapToDouble(One::dps).sorted().toArray();
            check(of[of.length / 2] > last, f + " tier " + t + " beats the last: " + of[of.length / 2] + " over " + last);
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
        check(Quality.odds(CarvingRules.FIRST_HAND, Design.FIRST)[Quality.PLAIN.ordinal()] > .6, "a first claw is mostly plain");
    }

    private static void learning() {
        Random random = new Random(2);
        Weapon won = new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "Ash tribe", true, Optional.empty());
        WeaponBook had = WeaponBook.EMPTY.with(won);
        WeaponBook.Done done = had.salvage(won.id(), 2, random);
        java.util.function.ToDoubleFunction<WeaponBook> knows = b -> b.points().values().stream().mapToDouble(n -> n).sum();
        check(had.salvage(won.id(), 2, 0.2, new java.util.Random(1)).learned() == had.salvage(won.id(), 2, new java.util.Random(1)).learned()
                && knows.applyAsDouble(had.salvage(won.id(), 2, 0.2, new java.util.Random(1)).book()) >= knows.applyAsDouble(had.salvage(won.id(), 2, new java.util.Random(1)).book()), "a talent learns more of pieces, and no more of carving");
        WeaponBook after = done.book();
        check(after.weapons().isEmpty() && Math.abs(after.points().get(Piece.LONG_HOOK) - CarvingRules.pointsFromSalvage(won)) < 1e-9, "its blade is learned first: " + after.points());
        check(Math.abs(CarvingRules.pointsFromSalvage(won) - 19) < .6, "a won iron weapon teaches 19: " + CarvingRules.pointsFromSalvage(won));
        check(done.learned() > 0 && after.stamina() == had.stamina() - 10, "it takes stamina and teaches");
        Weapon own = new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "me", false, Optional.empty());
        check(CarvingRules.pointsFromSalvage(own) < 5, "one's own work teaches little");

        WeaponBook twice = after.with(own).rested(24000, 20).with(won).salvage(won.id(), 2, random).book();
        check(twice.knows(Piece.LONG_HOOK) && twice.points().get(Piece.LONG_HOOK) == 25 && twice.points().getOrDefault(Piece.RIDGE_CUFF, 0.0) > 0, "what is over goes to the next: " + twice.points());

        WeaponBook book = WeaponBook.EMPTY;
        double given = 0, carving = 0;
        Growth carver = new Growth(0, java.util.Map.of(Skill.Attribute.TOUGHNESS, 2), java.util.Map.of(Skill.CARVING, 3), java.util.Set.of(), false);
        Weapon plain = new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "Ash tribe", true, Optional.empty());
        while (book.known().stream().filter(p -> p.family == Family.CLAW && !p.giant()).count() < 18 && given < 400) {
            book = book.rested(24000, 20).with(plain).salvage(plain.id(), 2, random).book();
            given += CarvingRules.pointsFromSalvage(plain);
            carving = SkillRules.after(carver, Skill.CARVING, carving, CarvingRules.TEACHES * CarvingRules.pointsFromSalvage(plain));
        }
        check(given >= 9 * 25 && given < 9 * 25 + 8, "tier II takes nine times 25: " + given);
        check(book.points().keySet().stream().allMatch(p -> p.tier == 2), "nothing of a closed tier is learned");
        WeaponBook.Done same = book.rested(24000, 20).with(plain).salvage(plain.id(), 2, random);
        check(same.book().points().equals(book.points()) && same.learned() > 0, "with all learned there is still skill in it");
        check(CarvingRules.hand(carving) > 42 && CarvingRules.hand(carving) < 60, "and a hand is about as sure as iron asks by then: " + carving);
        check(CarvingRules.hand(0) == 20 && CarvingRules.hand(300) == 100, "Carving goes from 0 to 300");
    }

    private static void making() {
        Random random = new Random(3);
        check(WeaponBook.EMPTY.canMake(Design.FIRST, 2) == Bar.NONE && WeaponBook.EMPTY.canMake(IRON, 2) == Bar.UNKNOWN_PIECE && WeaponBook.EMPTY.canMake(TIDE, 2) == Bar.TIER_CLOSED, "what can be made");
        check(CarvingRules.cost(Design.FIRST).equals(Map.of(Material.BONE, 7)) && CarvingRules.cost(IRON).equals(Map.of(Material.BONE, 3, Material.IRON, 5)), "materials");
        for (Piece p : claws()) for (var e : CarvingRules.remains(Design.FIRST.with(p)).entrySet())
            check(CarvingRules.cost(Design.FIRST.with(p)).getOrDefault(e.getKey(), 0) >= e.getValue(), "taking apart never gives more than making took: " + p);
        WeaponBook b = WeaponBook.EMPTY;
        int made = 0;
        while (b.canMake(Design.FIRST, 2) == Bar.NONE) {
            var done = b.make(UUID.randomUUID(), Design.FIRST, "me", 2, CarvingRules.FIRST_HAND, random);
            check(!done.weapon().won() && done.book().weapon(done.weapon().id()).isPresent(), "it is in the book");
            b = done.book();
            made++;
        }
        check(made == 13 && b.canMake(Design.FIRST, 2) == Bar.TIRED, "stamina for so many: " + made);
        check(b.rested(24000, 20).stamina() == CarvingRules.maxStamina(20), "a day at home gives it all back");
        check(b.canSalvage(UUID.randomUUID()) == Bar.GONE, "nothing there to take apart");
    }

    private static void wearing() {
        UUID me = UUID.randomUUID(), friend = UUID.randomUUID(), other = UUID.randomUUID();
        Weapon a = new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "me", true, Optional.empty()), c = new Weapon(UUID.randomUUID(), IRON, Quality.FINE, "me", true, Optional.empty());
        WeaponBook b = WeaponBook.EMPTY.with(a).with(c).wear(a.id(), me, false);
        check(b.wornBy(me, Way.BLOW).get().id().equals(a.id()) && b.canSalvage(a.id()) == Bar.WORN, "worn weapons aren't taken apart");
        b = b.wear(c.id(), me, false);
        check(b.wornBy(me, Way.BLOW).get().id().equals(c.id()) && b.weapon(a.id()).get().wearer().isEmpty(), "one at a time");
        b = b.wear(c.id(), friend, true);
        check(b.wornBy(me).isEmpty() && b.wornBy(friend).size() == 1, "on one body at a time");
        check(b.takeOff(friend).wornBy(friend).isEmpty() && b.takeOff(friend).weapons().size() == 2 && b.takeOff(me) == b, "off, and still there");
        Weapon tail = new Weapon(UUID.randomUUID(), MACE, Quality.PLAIN, "me", true, Optional.empty());
        WeaponBook both = b.with(tail).wear(a.id(), me, false).wear(tail.id(), me, false);
        check(both.wornBy(me).size() == 2 && both.wornBy(me, Way.HEAVY).get().id().equals(tail.id()) && both.wear(c.id(), me, false).wornBy(me).size() == 2, "a claw and a tail together");
        check(both.wear(tail.id(), friend, true).wornBy(friend).equals(List.of(both.wear(tail.id(), friend, true).weapon(tail.id()).get())), "a companion has only one");
        dressing(both, a, c, tail, me);
        WeaponBook mine = b;
        Armoury all = Armoury.EMPTY.with(me, x -> mine).handOver(c.id(), me, other);
        check(all.of(me).weapon(c.id()).isEmpty() && all.of(other).weapon(c.id()).filter(w -> !w.won() && w.wearer().isEmpty()).isPresent(), "handed over: gone here, there and not won there");
        check(all.handOver(c.id(), me, other) == all && all.with(me, x -> x) == all, "nothing to hand over changes nothing");
        check(c.title().equals("Fine iron long hook") && a.title().equals("Bone hooked rake"), c.title() + ", " + a.title());
        WeaponBook d = WeaponBook.EMPTY;
        for (Piece p : claws()) d = d.keep(IRON.with(p));
        check(d.designs().size() == WeaponBook.MOST_DESIGNS && d.keep(IRON).designs().getLast().equals(IRON) && !d.keep(IRON).forget(IRON).designs().contains(IRON), "designs");
    }

    /** The weapons on a draft in the creature editor. */
    private static void dressing(WeaponBook book, Weapon claw, Weapon other, Weapon tail, UUID me) {
        Dressing as = Dressing.of(book, me), swapped = as.with(other, book, false), less = as.without(tail.id());
        List<Weapon> was = as.weapons(book, f -> true);
        check(was.size() == 2 && Dressing.change(was, was).none(), "it begins with what is worn, and nothing to ask for");
        check(Set.copyOf(swapped.on()).equals(Set.of(other.id(), tail.id())) && as.with(other, book, true).on().equals(List.of(other.id())), "one for each way, and one in all on a companion");
        check(as.with(claw, book, false).on().size() == 2, "putting on what is on changes nothing");
        check(as.weapons(book, f -> f != Family.TAIL).equals(List.of(book.weapon(claw.id()).orElseThrow())) && as.on().size() == 2, "without the limb it isn't on, but isn't forgotten");
        check(as.weapons(book.without(claw.id()), f -> true).size() == 1, "one that is gone is off");
        // What is asked for comes to the same on the server, whichever it goes from and to.
        for (Dressing to : List.of(as, swapped, less, less.without(claw.id()), as.without(claw.id()), as.without(claw.id()).with(other, book, false))) {
            Dressing.Change change = Dressing.change(was, to.weapons(book, f -> true));
            WeaponBook after = change.off() == null ? book : book.takeOff(me);
            for (UUID id : change.wear()) after = after.wear(id, me, false);
            check(Set.copyOf(Dressing.of(after, me).on()).equals(Set.copyOf(to.on())), "the book ends as the draft: " + to);
        }
    }

    private static void prizes() {
        Random random = new Random(4);
        Set<Piece> known = java.util.EnumSet.copyOf(WeaponBook.EMPTY.known());
        for (Piece p : Piece.values()) if (p.tier == 2 && p != Piece.DISC_SPUR) known.add(p);
        for (int i = 0; i < 200; i++) {
            check(CarvingRules.prize(Family.CLAW, 1, known, random).topTier() == 1, "a raider's is of bone");
            Design d = CarvingRules.prize(Family.CLAW, 2, known, random);
            check(d.topTier() == 2 && d.spur() == Piece.DISC_SPUR, "a chief's has what is still lacking: " + d.code());
        }
    }

    private static List<Piece> claws() { return java.util.Arrays.stream(Piece.values()).filter(p -> p.family == Family.CLAW).toList(); }

    /** Every tail: never more over time than a plain slam and its budget, nor more ground covered, and each kind good for something. */
    private static void tails() {
        List<TailStats> all = new ArrayList<>();
        double[] last = {0};
        for (int t = 1; t <= 4; t++) {
            List<Double> gains = new ArrayList<>();
            for (Piece b : Piece.of(Family.TAIL, Slot.BLADE)) for (Piece k : Piece.of(Family.TAIL, Slot.KNUCKLE)) for (Piece o : Piece.of(Family.TAIL, Slot.BONE)) for (Piece s : Piece.of(Family.TAIL, Slot.SPUR)) {
                if (b.tier != t) continue;
                Weapon w = new Weapon(new UUID(0, 1), new Design(b, k, o, s), Quality.LEGENDARY, "", false, Optional.empty());
                TailStats is = w.tail(), held = w.heldTail(), plain = TailStats.of(w.design(), Quality.PLAIN);
                double gain = is.damage() * 160 / is.recharge(), ground = is.reach() * is.reach() / 2.2 / 2.2 * is.arc() / 180;
                if (gain > TailStats.MOST + 1e-6 || ground > TailStats.MOST_GROUND + 1e-6 || is.recharge() < TailStats.SOONEST || is.recharge() > TailStats.LATEST) check(false, "in budget: " + w.design().code() + " " + is);
                var other = is.shapeHeld(held);
                if (held.tier() > 2 || other.damage() / 1.5 / is.recharge() > held.damage() / held.recharge() + 1e-9 || other.damage() / 1.5 > held.damage() + 1e-9 || other.reach() > held.reach() || other.angle() > held.arc() || other.knockback() > held.push())
                    check(false, "held between players: " + w.design().code());
                all.add(is);
                if (k.tier == t && o.tier == t && s.tier == t) gains.add(plain.damage() * 160 / plain.recharge());
            }
            double mean = gains.stream().mapToDouble(d -> d).average().orElse(0);
            check(mean > last[0], "tails of tier " + t + " beat the last: " + mean + " over " + last[0]);
            last[0] = mean;
        }
        check(all.size() == 6144, "all tails");
        check(all.stream().mapToInt(TailStats::recharge).min().orElse(0) <= 135 && all.stream().mapToInt(TailStats::recharge).max().orElse(0) >= 175, "light ones come soon and heavy ones late: "
                + all.stream().mapToInt(TailStats::recharge).summaryStatistics());
        long edge = all.stream().filter(s -> s.recharge() == TailStats.SOONEST || s.recharge() == TailStats.LATEST).count();
        check(edge < all.size() / 5, "few are at an end of it: " + edge);
        TailStats first = TailStats.of(Design.FIRST_TAIL, Quality.PLAIN);
        check(first.damage() * 160 / first.recharge() > 1 && first.arc() == 220 && first.reach() == 2.2, "a first tail is worth wearing: " + first);
        TailStats mace = TailStats.of(MACE, Quality.PLAIN), pike = TailStats.of(new Design(Piece.PIKE, Piece.SPIKED_COLLAR, Piece.LONG_TAIL, Piece.HOOK_ROOT), Quality.PLAIN);
        check(mace.push() > 1.4 && pike.push() < 1.4 && pike.reach() == 2.2 + TailStats.MAX_REACH && pike.arc() == 90, "a mace pushes, a pike reaches: " + mace + pike);
        try {
            new Weapon(new UUID(0, 1), MACE, Quality.PLAIN, "", false, Optional.empty()).stats();
            check(false, "a tail has no claw's numbers");
        } catch (IllegalArgumentException expected) { check(true, ""); }
    }

    /** Jaws bite slower and harder than claws, over time as hard, and never from further off. */
    private static void jaws() {
        record Pair(WeaponStats jaw, WeaponStats claw) {}
        List<Pair> all = new ArrayList<>();
        for (int b = 0; b < 12; b++) for (int k = 0; k < 8; k++) for (int o = 0; o < 8; o++) for (int s = 0; s < 8; s++) {
            Design[] d = new Design[2];
            for (Family f : List.of(Family.JAW, Family.CLAW)) d[f == Family.JAW ? 0 : 1] = new Design(Piece.of(f, Slot.BLADE).get(b), Piece.of(f, Slot.KNUCKLE).get(k), Piece.of(f, Slot.BONE).get(o), Piece.of(f, Slot.SPUR).get(s));
            all.add(new Pair(WeaponStats.of(d[0], Quality.PLAIN), WeaponStats.of(d[1], Quality.PLAIN)));
        }
        check(all.stream().allMatch(p -> p.jaw.reach() == 0), "jaws reach no further than a bare hand");
        double pace = all.stream().mapToDouble(p -> p.jaw.rate() / p.claw.rate()).average().orElse(0), bite = all.stream().mapToDouble(p -> p.jaw.blow(STRONG) / p.claw.blow(STRONG)).average().orElse(0);
        double over = all.stream().mapToDouble(p -> p.jaw.blow(STRONG) * p.jaw.rate()).average().orElse(0) / all.stream().mapToDouble(p -> p.claw.blow(STRONG) * p.claw.rate()).average().orElse(0);
        check(pace > .75 && pace < .88 && bite > 1.15 && bite < 1.4, "slower and harder: " + pace + " " + bite);
        check(over > .97 && over < 1.08, "and as hard over time: " + over);
        check(all.stream().mapToDouble(p -> p.jaw.blow(STRONG)).max().orElse(0) < 8 * 1.75, "no bite is more than three quarters harder than a bare blow: " + all.stream().mapToDouble(p -> p.jaw.blow(STRONG)).max().orElse(0));
        WeaponStats first = WeaponStats.of(Design.FIRST_JAW, Quality.PLAIN);
        check(first.blow(STRONG) * first.rate() > 16 * .96, "holding on costs first jaws next to nothing over a bare mouth: " + first + " " + first.blow(STRONG));
    }

    /** Every shooter: near the plain shots in a second, a burst and a whole cycle, each piece good for something, and no kind the best at all of it. */
    private static void shooters() {
        List<ShooterStats> all = new ArrayList<>();
        double last = 0;
        for (int t = 1; t <= 4; t++) {
            List<Double> gains = new ArrayList<>();
            for (Piece b : Piece.of(Family.SHOOTER, Slot.BLADE)) for (Piece k : Piece.of(Family.SHOOTER, Slot.KNUCKLE)) for (Piece o : Piece.of(Family.SHOOTER, Slot.BONE)) for (Piece s : Piece.of(Family.SHOOTER, Slot.SPUR)) {
                if (b.tier != t) continue;
                Weapon w = new Weapon(new UUID(0, 1), new Design(b, k, o, s), Quality.LEGENDARY, "", false, Optional.empty());
                ShooterStats is = w.shooter(), held = w.heldShooter();
                String code = w.design().code() + " " + is;
                if (is.firing() > ShooterStats.MOST_FIRING || is.burst() > ShooterStats.MOST_BURST + 1e-9 || is.cycle() > ShooterStats.MOST_CYCLE) check(false, "in budget: " + code + " " + is.firing() + " " + is.burst() + " " + is.cycle());
                if (is.rule().shots() < 2 || is.rule().shots() > 15 || is.worth() > 2.1 || is.rule().coolTicks() < 60 || is.rule().coolTicks() > 260) check(false, "sane: " + code);
                double share = is.playerShare(held);
                if (held.tier() > 2 || share <= 0 || share > 1 || is.firing() * share > held.firing() + 1e-9 || is.burst() * share > held.burst() + 1e-9) check(false, "held between players: " + code);
                double[] reach = switch (is.kind()) { case CUT -> new double[]{20, 28}; case PIERCE -> new double[]{30, 40}; case BLUNT -> new double[]{20, 26}; };
                if (is.rule().reach() < reach[0] - 1e-9 || is.rule().reach() > reach[1] + 1e-9 || is.count() != (is.kind() != Kind.CUT ? 1 : t == 1 ? 3 : t == 4 ? 5 : 4)) check(false, "reach and darts: " + code);
                all.add(is);
                if (k.tier == t && o.tier == t && s.tier == t) gains.add(ShooterStats.of(w.design(), Quality.PLAIN).cycle());
            }
            double mean = gains.stream().mapToDouble(d -> d).average().orElse(0);
            check(mean > last, "shooters of tier " + t + " beat the last: " + mean + " over " + last);
            last = mean;
        }
        check(all.size() == 6144, "all shooters");
        ShooterStats first = ShooterStats.of(Design.FIRST_SHOOTER, Quality.PLAIN);
        double plain = Math.max(Strain.rate(Shot.QUILLS, Strain.shots(Shot.QUILLS)), Strain.rate(Shot.ACID, Strain.shots(Shot.ACID)));
        check(first.cycle() > plain * .98 && first.cycle() < plain * 1.1, "a first shooter is about as good as the best plain shot: " + first.cycle() + " " + plain);
        check(all.stream().mapToDouble(ShooterStats::cycle).max().orElse(0) < plain * 1.16, "and the best little better");
        Design dart = new Design(Piece.LONG_DART, Piece.FLARED_MUZZLE, Piece.LONG_BARREL, Piece.HEAVY_SAC);
        ShooterStats far = ShooterStats.of(dart, Quality.PLAIN), near = ShooterStats.of(dart.with(Piece.RAZOR_FAN), Quality.PLAIN), lump = ShooterStats.of(dart.with(Piece.RAM_SHOT), Quality.PLAIN);
        check(far.rule().reach() > near.rule().reach() + 8 && far.firing() < near.firing() * .85, "a dart flies further for less: " + far + near);
        check(lump.splash() > 1.5 && lump.rule().speed() == 0 && near.fan() > 0 && far.fan() == 0, "a lump splashes: " + lump);
        check(ShooterStats.of(dart.with(Piece.GREAT_SAC), Quality.PLAIN).rule().shots() > ShooterStats.of(dart.with(Piece.PLAIN_SAC), Quality.PLAIN).rule().shots(), "a big sac has more shots in it");
        check(ShooterStats.of(dart.with(Piece.CROWN_MUZZLE), Quality.PLAIN).rule().spread() < ShooterStats.of(dart.with(Piece.PLAIN_MUZZLE), Quality.PLAIN).rule().spread(), "a good muzzle shoots straighter");
        // Stopping before it overheats never pays more.
        for (ShooterStats s : List.of(first, far, near, lump)) for (int k = 1; k < s.rule().shots(); k++)
            check(20 * k * s.worth() / (k * s.rule().every() + Strain.BREATH_TICKS + s.rule().coolTicks() * (double) k / s.rule().shots()) <= s.cycle(), "a full burst is worth it");
        for (Shot part : List.of(Shot.SPIT, Shot.QUILLS, Shot.ACID)) check(first.creature(part) * first.count() / part.cooldownTicks / .015 < 1.1 && far.creature(part) > 0, "a creature's keeps its part's pace: " + part);
    }

    /** What one kind of weapon teaches of another. */
    private static void shared() {
        WeaponBook none = WeaponBook.EMPTY;
        java.util.function.Function<Map<Piece, Double>, WeaponBook> knowing = m -> new WeaponBook(m, 100, List.of(), List.of());
        check(none.needed(Piece.LONG_TAIL) == 70 && knowing.apply(Map.of(Piece.LONG_BONE, 70.0)).needed(Piece.LONG_TAIL) == 35, "a bone learned halves the tail bone in its place");
        check(knowing.apply(Map.of(Piece.TWIN_SICKLE, 70.0)).needed(Piece.FANTAIL) == 70, "but never a tip");
        WeaponBook halves = knowing.apply(Map.of(Piece.LONG_BONE, 40.0, Piece.LONG_TAIL, 40.0));
        check(!halves.knows(Piece.LONG_BONE) && !halves.knows(Piece.LONG_TAIL), "two halves make no whole");
        check(knowing.apply(Map.of(Piece.LONG_BONE, 70.0, Piece.LONG_TAIL, 40.0)).knows(Piece.LONG_TAIL), "and what is half learned already may be enough");
        Weapon mace = new Weapon(UUID.randomUUID(), MACE, Quality.PLAIN, "Ash tribe", true, Optional.empty());
        WeaponBook b = none;
        Random random = new Random(6);
        for (int i = 0; i < 40; i++) b = b.rested(24000, 20).with(mace).salvage(mace.id(), 2, random).book();
        check(b.points().keySet().stream().allMatch(p -> p.family == Family.TAIL && p.tier == 2) && b.known().size() == none.known().size() + 9, "a tail teaches tails: " + b.points());
        int own = 0;
        for (int i = 0; i < 4000; i++) if (CarvingRules.prize(Set.of(Family.CLAW), 2, Set.of(), random).family() == Family.CLAW) own++;
        check(Math.abs(own / 4000.0 - .75) < .03, "three prizes in four can be worn: " + own);
        own = 0;
        for (int i = 0; i < 4000; i++) if (CarvingRules.prize(Set.of(), 2, Set.of(), random).family() == Family.CLAW) own++;
        check(Math.abs(own / 4000.0 - 1.0 / Family.values().length) < .03, "and any for nobody in particular: " + own);
    }

    /** What a battle leaves. */
    private static void spoils() {
        Random random = new Random(5);
        java.util.function.BiFunction<Integer, Integer, List<Integer>> troops = java.util.Collections::nCopies;
        check(CarvingRules.spoils(List.of(), Set.of(), Set.of(), random).isEmpty(), "nobody beaten, nothing won");
        for (int n : new int[]{8, 16, 40, 48, 64, 500}) check(CarvingRules.spoils(troops.apply(n, 3), Set.of(), Set.of(), random).size() == Math.min(6, n / 8), "one for each eight of " + n);
        int few = 0;
        for (int i = 0; i < 8000; i++) few += CarvingRules.spoils(troops.apply(12, 1), Set.of(), Set.of(), random).size();
        check(Math.abs(few / 8000.0 - 1.5) < .03, "the last few have their chance: " + few / 8000.0);
        int[] want = {1, 1, 2, 2, 3, 3};
        for (int t = 1; t <= 6; t++) for (var p : CarvingRules.spoils(troops.apply(48, t), Set.of(), Set.of(), random)) check(p.design().blade().tier == want[t - 1] && p.design().topTier() == want[t - 1], "a tier " + t + " troop's: " + p);
        for (var p : CarvingRules.spoils(troops.apply(48, 3), Set.of(), WeaponBook.EMPTY.known(), random)) check(!WeaponBook.EMPTY.known().containsAll(p.design().pieces()), "each teaches something");
        check(CarvingRules.spoils(troops.apply(20, 5), Set.of(), Set.of(), new java.util.SplittableRandom(9)).equals(CarvingRules.spoils(troops.apply(20, 5), Set.of(), Set.of(), new java.util.SplittableRandom(9))), "the same luck gives the same weapons");
        check(CarvingRules.openTier(false, false, WeaponBook.EMPTY.known()) == 2 && CarvingRules.openTier(true, false, Set.of()) == 3 && CarvingRules.openTier(true, true, Set.of()) == 4, "what opens when");
        check(CarvingRules.openTier(true, false, Set.of(Piece.TWIN_SPUR)) == 4 && CarvingRules.openTier(false, true, Set.of()) == 2, "what was learned stays open");
    }

    /** What a city orders: one every three days, three at most, and always something that can be made and is worth making. */
    private static void orders() {
        java.util.Set<Integer> none = java.util.Set.of();
        java.util.Set<Piece> asked = new java.util.HashSet<>();
        java.util.Random ids = new java.util.Random(5);
        for (int n = 0; n < 200; n++) {
            UUID city = new UUID(ids.nextLong(), ids.nextLong());
            int level = 1 + n % 4;
            List<WeaponOrders.Order> last = WeaponOrders.open(city, level, 99, none);
            int fresh = 0;
            for (long day = 100; day < 130; day++) {
                List<WeaponOrders.Order> now = WeaponOrders.open(city, level, day, none);
                if (now.size() != 3 || now.get(0).days() < 1 || now.get(0).days() > 3 || now.get(2).days() > 9 || now.get(2).days() < 7) check(false, "three orders, each open for nine days: " + now);
                for (WeaponOrders.Order o : now) {
                    WeaponOrders.Order was = last.stream().filter(x -> x.round() == o.round()).findFirst().orElse(null);
                    if (was == null) fresh++;
                    else if (was.blade() != o.blade() || was.days() != o.days() + 1) check(false, "an order stays what it was: " + was + o);
                    if (WeaponOrders.over(o.round(), day)) check(false, "an open order is remembered: " + o);
                    if (o.blade().tier > (level == 1 ? 2 : 3) || level > 1 && o.blade().tier == 1) check(false, "a tier for the city: " + level + o);
                    if (!o.fits(o.likely(), Quality.PLAIN) || o.likely().tier() != o.blade().tier) check(false, "the picture is of one that fits: " + o);
                    asked.add(o.blade());
                }
                last = now;
            }
            if (fresh != 10) check(false, "one every three days: " + fresh);
            WeaponOrders.Order gone = last.get(1);
            if (WeaponOrders.open(city, level, 129, java.util.Set.of(gone.round())).contains(gone) || !WeaponOrders.over(gone.round(), 150)) check(false, "a filled one is gone");
        }
        check(asked.size() == java.util.Arrays.stream(Piece.values()).filter(p -> p.slot == Slot.BLADE && p.tier < 4 && !p.giant()).count(), "every blade under tier IV is asked for: " + asked.size());

        WeaponOrders.Order hook = new WeaponOrders.Order(1, Piece.LONG_HOOK, 2), again = new WeaponOrders.Order(2, Piece.LONG_HOOK, 5);
        Design d = hook.likely();
        Weapon plain = new Weapon(new UUID(0, 1), d, Quality.PLAIN, "", false, Optional.empty()), fine = new Weapon(new UUID(0, 2), d, Quality.FINE, "", false, Optional.empty()),
                poor = new Weapon(new UUID(0, 3), d, Quality.POOR, "", false, Optional.empty()), other = new Weapon(new UUID(0, 4), Design.FIRST_TAIL, Quality.PLAIN, "", false, Optional.empty());
        check(hook.pays(d, Quality.PLAIN) == Math.round(plain.worth() * 1.5), "an order pays one and a half times its worth: " + hook.pays(d, Quality.PLAIN));
        Design dear = d;
        for (Piece p : d.pieces()) if (p.slot != Slot.BLADE) dear = dear.with(Piece.of(p.family, p.slot).stream().filter(x -> x.tier == 4).findFirst().orElseThrow());
        check(hook.fits(dear, Quality.PLAIN) && hook.pays(dear, Quality.PLAIN) == hook.pays(d, Quality.PLAIN), "and no more for pieces it didn't ask for");
        WeaponOrders.Sale one = WeaponOrders.sell(List.of(hook), List.of(plain, fine, poor, other)), two = WeaponOrders.sell(List.of(hook, again), List.of(plain, fine, poor, other));
        check(one.filled().equals(java.util.Map.of(fine.id(), 1)) && one.ordered() == hook.pays(d, Quality.FINE), "an order takes the best one: " + one);
        check(two.filled().equals(java.util.Map.of(fine.id(), 1, plain.id(), 2)) && two.total() > one.total(), "and the next order the next: " + two);
        check(one.prices().size() == 4 && one.prices().get(poor.id()) == MarketRules.weapon(d, Quality.POOR) && one.total() - one.ordered() == MarketRules.weapon(d, Quality.PLAIN) + MarketRules.weapon(d, Quality.POOR) + MarketRules.weapon(Design.FIRST_TAIL, Quality.PLAIN), "the market buys the rest: " + one);
        check(WeaponOrders.sell(List.of(), List.of()).total() == 0, "nothing for nothing");
    }

    /** A damaged save, and a book with no room left. */
    private static void limits() {
        WeaponBook odd = new WeaponBook(java.util.Map.of(Piece.LONG_HOOK, Double.NaN, Piece.THORN_SPUR, 3.0), Double.NaN, List.of(), List.of());
        check(odd.stamina() == CarvingRules.maxStamina(CarvingRules.FIRST_HAND) && odd.points().size() == 1, "numbers that are none are put right");
        check(new WeaponBook(java.util.Map.of(), 1e9, List.of(), List.of()).stamina() == CarvingRules.maxStamina(CarvingRules.BEST_HAND), "and kept in bounds");
        WeaponBook full = WeaponBook.EMPTY;
        while (full.weapons().size() < WeaponBook.MOST_WEAPONS) full = full.with(new Weapon(UUID.randomUUID(), Design.FIRST, Quality.PLAIN, "", true, Optional.empty()));
        check(full.canMake(Design.FIRST, 2) == Bar.FULL, "no room to make one");
        WeaponBook after = full.won(new Weapon(UUID.randomUUID(), IRON, Quality.PLAIN, "", true, Optional.empty()), 2, new Random(1)).book();
        check(after.weapons().equals(full.weapons()) && !after.points().isEmpty(), "a prize with no room teaches instead, and nothing owned goes");
    }

    /** Books on a weapon: two at most, one of them for damage, never past their ceiling. */
    private static void enchants() {
        Weapon claw = new Weapon(new UUID(0, 1), Design.FIRST, Quality.PLAIN, "me", false, Optional.empty()), sharp = claw.with(Enchant.SHARPNESS, 5);
        check(claw.enchants().isEmpty() && sharp.enchants().equals(java.util.Map.of(Enchant.SHARPNESS, 3)), "a high book counts as the most allowed");
        check(Enchant.SHARPNESS.bar(claw, 1) == Enchant.Bar.NONE && Enchant.POWER.bar(claw, 1) == Enchant.Bar.FAMILY, "only what fits");
        check(Enchant.SHARPNESS.bar(sharp, 5) == Enchant.Bar.HAS && Enchant.SMITE.bar(sharp, 3) == Enchant.Bar.DAMAGE, "one kind of damage, and none twice");
        Weapon full = sharp.with(Enchant.KNOCKBACK, 2);
        check(full.enchants().size() == 2 && Enchant.FIRE_ASPECT.bar(full, 1) == Enchant.Bar.FULL, "two and no more");
        WeaponBook worn = WeaponBook.EMPTY.with(full).wear(full.id(), new UUID(1, 1), false);
        check(worn.weapon(full.id()).orElseThrow().enchants().equals(full.enchants()) && worn.takeOff(new UUID(1, 1)).weapon(full.id()).orElseThrow().enchants().equals(full.enchants()), "they stay when it is put on and taken off");
        java.util.Map<Enchant, Integer> all = new java.util.EnumMap<>(Enchant.class);
        for (Enchant e : Enchant.values()) all.put(e, 99);
        all.put(Enchant.KNOCKBACK, -1);
        var clean = new Weapon(new UUID(0, 2), Design.FIRST, Quality.PLAIN, "", false, Optional.empty(), all).enchants();
        check(clean.equals(java.util.Map.of(Enchant.SHARPNESS, 3, Enchant.FIRE_ASPECT, 1)), "a damaged save is put right: " + clean);
        for (Enchant e : Enchant.values()) check(Enchant.byId(e.id()).orElseThrow() == e && e.damage(99) < .151 && e.cost(99) == Enchant.LEVELS * e.most, e + " has a low ceiling");
    }

    /** Every piece can be drawn on an arm, and the picture knows which box is which piece's (the Shape view points at them). */
    private static void looks() {
        // A list draws any weapon on whatever body there is, also one that has a mouth already.
        for (Genome of : List.of(WeaponSheet.body(null), GenomeEdits.addPart(WeaponSheet.body(null), RealParts.PARTS.get("primordia:mouth_basic").orElseThrow()))) for (Family f : Family.values()) {
            Design d = Design.first(f);
            Genome ready = WeaponLook.ready(of, f, RealParts.PARTS).orElseThrow(), with = WeaponLook.on(ready, d, RealParts.PARTS);
            CreatureRig bones = new CreatureRig(with, WeaponSheet.PARTS);
            CreatureLook drawn = CreatureLook.build(with, WeaponSheet.PARTS, bones, WeaponSheet.ART);
            check(WeaponLook.slots(drawn, with, f, WeaponSheet.mesh(with, drawn, bones).boxes(), WeaponSheet.ART).contains(Slot.BLADE), f + " is drawn on a body without a place for it");
        }
        Genome body = WeaponSheet.body(null);
        Genome spits = WeaponSheet.shooting(body, false), sac = WeaponSheet.shooting(body, true);
        CreatureRig rig = new CreatureRig(body, RealParts.PARTS);
        List<Design> all = new java.util.ArrayList<>();
        for (Piece p : Piece.values()) all.add(Design.first(p.family).with(p));
        for (Piece bone : Piece.of(Family.CLAW, Slot.BONE)) for (Piece spur : Piece.of(Family.CLAW, Slot.SPUR)) all.add(IRON.with(bone).with(spur));
        for (Design d : all) {
            Genome shown = WeaponLook.on(d.family() == Family.SHOOTER ? all.indexOf(d) % 2 == 0 ? spits : sac : body, d, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(shown, WeaponSheet.PARTS, rig, WeaponSheet.ART);
            Set<Slot> there = new java.util.HashSet<>(WeaponLook.slots(look, shown, d.family(), WeaponSheet.mesh(shown, look, rig).boxes(), WeaponSheet.ART));
            Set<Slot> want = java.util.EnumSet.allOf(Slot.class);
            if (d.spur() == Piece.NO_SPUR) want.remove(Slot.SPUR);
            there.remove(null);
            check(there.equals(want), d.code() + " is drawn with " + there);
        }
        Genome shown = WeaponLook.on(body, IRON, RealParts.PARTS);
        String id = shown.parts().get(WeaponLook.place(body, Family.CLAW, RealParts.PARTS)).partId();
        check(RealParts.PARTS.get(id).isEmpty() && WeaponSheet.PARTS.get(id).isPresent(), "a drawn weapon is no part of a body");
        check(!body.equals(shown) && WeaponLook.on(body.withParts(List.of()), IRON, RealParts.PARTS).parts().isEmpty(), "and needs arms");
        Genome both = WeaponLook.on(body, List.of(IRON, MACE), RealParts.PARTS);
        check(both.parts().stream().filter(p -> WeaponSheet.PARTS.get(p.partId()).isPresent() && RealParts.PARTS.get(p.partId()).isEmpty()).count() == 2, "a claw and a tail are drawn together");
        Design jaws = Design.FIRST_JAW.with(Piece.FANGS);
        check(!WeaponLook.on(body, jaws, RealParts.PARTS).equals(body), "jaws take the place of a mouth");
        check(!spits.equals(body) && WeaponLook.on(spits, jaws, RealParts.PARTS).equals(spits), "but not of one that shoots");
        Genome beam = body.withParts(java.util.stream.Stream.concat(java.util.stream.Stream.of(new dev.primordia.core.genome.PartPlacement("primordia:beam_organ", .5, 0, null, 1, false, dev.primordia.core.genome.PartShape.DEFAULT)), spits.parts().stream()).toList());
        Genome four = dev.primordia.core.genome.GenomeEdits.addPart(body, RealParts.PARTS.get("primordia:arm_claw").orElseThrow());
        var arms = WeaponLook.places(four, Family.CLAW, RealParts.PARTS);
        Genome moved = dev.primordia.core.genome.GenomeEdits.toFront(four, arms.getLast());
        check(arms.size() == 2 && WeaponLook.place(moved, Family.CLAW, RealParts.PARTS) == 0 && moved.parts().getFirst().equals(four.parts().get(arms.getLast())), "a weapon can go on any of several arms");
        check(WeaponLook.place(body, Family.SHOOTER, RealParts.PARTS) < 0 && WeaponLook.place(sac, Family.SHOOTER, RealParts.PARTS) == sac.parts().size() - 1, "a shooter needs a part that shoots");
        check(!Shot.of(dev.primordia.core.part.StatCalculator.profile(beam, RealParts.PARTS).abilities()).equals(Optional.of(Shot.BEAM)) || WeaponLook.place(beam, Family.SHOOTER, RealParts.PARTS) < 0, "and never takes a beam's place");
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
