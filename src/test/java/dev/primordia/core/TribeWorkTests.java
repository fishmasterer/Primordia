package dev.primordia.core;

import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.battle.Impact;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleAssignment.Member;
import dev.primordia.core.tribe.RoleAssignment.Unlocks;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.civ.vehicle.GiantCharm;
import dev.primordia.core.tribe.TribeGiantRules;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.DrumRules;
import dev.primordia.core.tribe.RaidWays;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalRaidRules;
import dev.primordia.core.tribe.TribeTactics;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.tribe.Weapon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dependency-free checks for tribe roles, skills and orders. Run with {@code ./gradlew tribeWorkTests}. */
public final class TribeWorkTests {
    private static int passed, failed;

    public static void main(String[] args) {
        skills();
        giants();
        unlocks();
        assignment();
        orders();
        numbers();
        stuckWalks();
        huts();
        rooms();
        tactics();
        drums();
        blows();
        System.out.println("Tribe work tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Giants by a camp: the way round it, the song and the morning. */
    static void giants() {
        double b = TribeGiantRules.BERTH;
        check("a giant may pass a camp at a distance, not through it", TribeGiantRules.clear(-100, b + 1, 100, b + 1) && !TribeGiantRules.clear(-100, 10, 100, 10));
        check("nor end its walk there", !TribeGiantRules.clear(100, 0, 20, 0) && !TribeGiantRules.clear(20, 0, 20, 0));
        check("one that is there already may only walk off", TribeGiantRules.clear(20, 0, 50, 5) && !TribeGiantRules.clear(20, 0, -90, 0));
        check("a chief alone needs four songs, one with a full band two", 4 * TribeGiantRules.song(0) >= GiantCharm.NEEDED && 3 * TribeGiantRules.song(0) < GiantCharm.NEEDED
                && 2 * TribeGiantRules.song(3) >= GiantCharm.NEEDED && TribeGiantRules.song(9) == TribeGiantRules.song(3));
        long m = TribeGiantRules.morning(24_000 * 3 + 18_000);
        check("a guest stays the night and goes in the morning", m == 24_000 * 3 + TribeLifeRules.NIGHT_TO && !TribeGiantRules.leaves(m - 1, m) && TribeGiantRules.leaves(m, m));
        check("one that comes at dawn stays the next night too", TribeGiantRules.morning(24_000 * 3 + 23_500) == 24_000 * 4 + TribeLifeRules.NIGHT_TO);
        check("a clock turned back doesn't keep it", TribeGiantRules.leaves(0, m));
    }

    /** Drum posts: where the line stands, when it goes back and how long a drum that called for nothing isn't heeded. */
    static void drums() {
        check("a drum by the Totem keeps the line before the Totem, one at the gate stands outside it, none stands far out",
                DrumRules.out(3) == DrumRules.NEAR && DrumRules.out(10) == 12 && DrumRules.out(40) == DrumRules.FAR);
        check("a raid that has all fallen hasn't slipped past", !DrumRules.slipped(new double[0], new double[0], 12));
        check("only the third raid turns, by an eighth to a quarter, and the proud never do", RaidWays.turn(RivalKind.HUNGRY, 1, 0.9) == 0 && RaidWays.turn(RivalKind.PROUD, 9, 0.9) == 0
                && Math.abs(RaidWays.turn(RivalKind.WARLIKE, 2, 0.5) - Math.PI / 4) < 1e-9 && Math.abs(RaidWays.turn(RivalKind.WARLIKE, 2, 0) + Math.PI / 2) < 1e-9);
        check("beaten at a drum twice, then once another way, then from the start", RaidWays.beaten(0, true, false) == 1 && RaidWays.beaten(1, true, false) == 2 && RaidWays.beaten(2, true, true) == 0
                && RaidWays.beaten(1, false, false) == 0);
        check("the hungry hold most, the proud never", TribeTactics.raid(false, 4, true, 0.7, RaidWays.holds(RivalKind.HUNGRY)) == TribeTactics.Raid.HOLD
                && TribeTactics.raid(false, 4, true, 0, RaidWays.holds(RivalKind.PROUD)) == TribeTactics.Raid.CHARGE);
        check("a drum calls everyone until it is set, then 3, 5 or 8, and round again", DrumRules.crew(0) == 0 && DrumRules.crew(1) == 3 && DrumRules.crew(3) == 8 && DrumRules.crew(DrumRules.SETTINGS) == 0);
        check("raiders before the line keep it there", !DrumRules.slipped(new double[] {20, 25}, new double[] {8, 13}, 12));
        check("one who struggles with the line hasn't slipped past it", !DrumRules.slipped(new double[] {10}, new double[] {3}, 12));
        check("one who is nearer the food than the line is brings it back, whoever else is there", DrumRules.slipped(new double[] {20, 11}, new double[] {8, 12}, 12));
        check("a raid on the other side brings it back", DrumRules.slipped(new double[] {28}, new double[] {40}, 12));
        check("a raid's line keeps the ground between it and the tribe's, short of where raiders come from", DrumRules.raidLine(0) == TribeTactics.RAID_LINE
                && DrumRules.raidLine(12) == 20 && DrumRules.raidLine(DrumRules.FAR) == 22 && DrumRules.raidLine(14) < RivalRaidRules.SPAWN_MIN && DrumRules.raidLine(-9) == TribeTactics.RAID_LINE);
        check("they look for 15 seconds, longer for a foe, a minute at most", !DrumRules.over(299, 299) && DrumRules.over(300, 300) && !DrumRules.over(900, 10) && DrumRules.over(1200, 0));
        check("a drum that cries wolf is heeded less and less", DrumRules.deaf(0) == 0 && DrumRules.deaf(1) == 600 && DrumRules.deaf(2) == 1200 && DrumRules.deaf(4) == 4800 && DrumRules.deaf(99) == 4800);
    }

    /** Charge and Hold: what a line does to a charge, who goes for whom, and how a raid fights. */
    static void tactics() {
        check("a line faces what is before it and beside it, not what is behind", TribeTactics.front(0, 1, 0, 3) && TribeTactics.front(0, 1, 3, 0.1) && !TribeTactics.front(0, 1, 0, -3)
                && !TribeTactics.front(0, 1, 1, -2));
        double front = TribeTactics.heldTakes(true, false, 1), shield = TribeTactics.heldTakes(true, true, 1), back = TribeTactics.heldTakes(false, true, 1);
        check("held: less from the front, less still with a shield, more from behind: " + front + " " + shield + " " + back, shield < front && front < 1 && back > 1);
        check("a tough body holds better and a fast one charges better, within bounds", TribeTactics.heldTakes(true, false, 1.5) < front && TribeTactics.heldTakes(true, false, 9) == TribeTactics.heldTakes(true, false, 1.5)
                && TribeTactics.chargeBlow(1.5) > TribeTactics.chargeBlow(0.5) && TribeTactics.chargeBlow(0.5) > 1 && TribeTactics.chargeBlow(9) <= 1.75);
        check("a charge on a facing line does less than any blow, one from behind more", TribeTactics.BROKEN * front < 1 && TribeTactics.chargeBlow(0.5) * back > 1.5);
        java.util.Set<String> spots = new java.util.HashSet<>();
        double middle = 0;
        for (int i = 0; i < 14; i++) {
            double[] at = TribeTactics.place(i, 14, 1.5);
            spots.add(at[0] + "," + at[1]);
            middle += at[0];
        }
        check("fourteen stand in two even rows, nobody on another", spots.size() == 14 && Math.abs(middle) < 1e-9 && TribeTactics.place(13, 14, 1.5)[1] > 0 && TribeTactics.place(6, 14, 1.5)[1] == 0);
        int[] whose = TribeTactics.share(new double[][] {{1, 5}, {1, 5}, {1, 5}, {1, 5}});
        check("four share two foes out evenly", java.util.Arrays.stream(whose).filter(w -> w == 0).count() == 2 && java.util.Arrays.stream(whose).filter(w -> w == 1).count() == 2);
        check("nobody to fight, nobody to share", TribeTactics.share(new double[][] {{}, {}})[1] == -1 && TribeTactics.share(new double[0][]).length == 0);
        check("the nearest three help, fewer when some do already, none from afar", TribeTactics.helpers(new double[] {9, 2, 13, 5, 1}, 0).equals(List.of(4, 1, 3))
                && TribeTactics.helpers(new double[] {9, 2, 13, 5, 1}, 2).equals(List.of(4)) && TribeTactics.helpers(new double[] {2}, 5).isEmpty());
        check("the first raid charges; later ones may hold, given three of them and open ground", TribeTactics.raid(true, 6, true, 0) == TribeTactics.Raid.CHARGE
                && TribeTactics.raid(false, 3, true, 0.4) == TribeTactics.Raid.HOLD && TribeTactics.raid(false, 3, true, 0.6) == TribeTactics.Raid.CHARGE
                && TribeTactics.raid(false, 2, true, 0) == TribeTactics.Raid.CHARGE && TribeTactics.raid(false, 6, false, 0) == TribeTactics.Raid.CHARGE);
        check("old saves: Rally is Follow and Defend is Hold", TribeOrder.parse("RALLY") == TribeOrder.FOLLOW && TribeOrder.parse("DEFEND") == TribeOrder.HOLD);
        for (TribeOrder o : TribeOrder.values()) check(o + " is read back as it was saved", TribeOrder.parse(o.saved()) == o);
    }

    /** What a tribe's people fight with, and how hard their blows look. */
    static void blows() {
        Genome horned = null, armed = null, plain = null;
        for (long world = 3; world < 40; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) {
            Genome g = RealParts.species(world, row, 0);
            FightStyle s = FightStyle.of(g, null).stance();
            if (s == FightStyle.HORN && horned == null) horned = g;
            if (s == FightStyle.BLADE && armed == null) armed = g;
            if (s == FightStyle.JAWS && plain == null) plain = g;
        }
        check("there are bodies with horns, arms and jaws to try", horned != null && armed != null && plain != null);
        if (horned == null || armed == null || plain == null) return;
        check("horns thrust, and a tail or jaws fight with themselves", FightStyle.of(horned, null).strikes().contains(FightStyle.HORN) && FightStyle.of(plain, null).stance() == FightStyle.JAWS);
        for (Weapon w : Weapon.values()) {
            check("arms swing a " + w.id(), FightStyle.of(armed, w).strikes().equals(List.of(FightStyle.BLADE)));
            check("a body without arms swings a " + w.id() + " with its head, not its jaws", FightStyle.of(plain, w).strikes().equals(List.of(w == Weapon.SPEAR ? FightStyle.HORN : FightStyle.TUSK)));
        }
        check("a tribe's people don't know the great blows", !FightStyle.of(armed, Weapon.AXE).grand() && !FightStyle.of(horned, null).grand());
        Impact light = Impact.of(Impact.Kind.HIT, 0.03, 1), hard = Impact.of(Impact.Kind.HIT, 0.3, 1), charge = Impact.of(Impact.Kind.CHARGED, 0, 1);
        check("a hard blow throws further and holds longer than a light one", hard.shove() > light.shove() && hard.hold() > light.hold() && hard.heavy() && !light.heavy());
        check("a bigger striker throws further, never further than a charge", Impact.of(Impact.Kind.HIT, 0.1, 4).shove() > Impact.of(Impact.Kind.HIT, 0.1, 0.25).shove()
                && Impact.of(Impact.Kind.HIT, 5, 100).shove() <= charge.shove() && charge.hold() <= 3);
        check("a shot stops nobody", Impact.of(Impact.Kind.SHOT, 0.5, 1).hold() == 0);
    }

    static void rooms() {
        for (HutKind k : HutKind.values()) {
            var bp = dev.primordia.core.tribe.HutRoom.blueprint(dev.primordia.core.tribe.HutRoom.id(k));
            check(k.title() + (k.small() ? " is furniture, never a room" : " can be a room, recorded by its marker alone"),
                    k.small() ? bp.isEmpty() : bp.isPresent() && bp.get().cells().size() == 1);
        }
        check("no other blueprint is a room", !dev.primordia.core.tribe.HutRoom.isRoom(HutKind.DEN.blueprint()) && !dev.primordia.core.tribe.HutRoom.isRoom(null));
        check("a room must be big enough, reached and paid, in that order",
                dev.primordia.core.tribe.HutRoom.missing(HutKind.DEN, 8, false, 0, 120).equals(java.util.Optional.of(dev.primordia.core.tribe.HutRoom.Missing.SMALL))
                && dev.primordia.core.tribe.HutRoom.missing(HutKind.DEN, 9, false, 0, 120).equals(java.util.Optional.of(dev.primordia.core.tribe.HutRoom.Missing.NO_WAY))
                && dev.primordia.core.tribe.HutRoom.missing(HutKind.DEN, 9, true, 119, 120).equals(java.util.Optional.of(dev.primordia.core.tribe.HutRoom.Missing.NO_FOOD))
                && dev.primordia.core.tribe.HutRoom.missing(HutKind.DEN, 9, true, 120, 120).isEmpty());
        check("the drums need more room", dev.primordia.core.tribe.HutRoom.missing(HutKind.DRUM_CIRCLE, 19, true, 60, 60).isPresent());
    }

    static void hutPaintAndStyles() {
        check("hut paint is paid with oak planks", HutRules.paidWith("primordia:painted_planks").equals("minecraft:oak_planks")
                && HutRules.substitute("primordia:tribe_pennant").equals("minecraft:oak_planks"));
        check("wooden stairs are cut from planks", "minecraft:spruce_planks".equals(HutRules.substitute("minecraft:spruce_stairs"))
                && HutRules.substitute("minecraft:stone_stairs") == null);
        java.util.Map<String, Integer> need = new java.util.TreeMap<>(java.util.Map.of("primordia:painted_planks", 10, "minecraft:oak_planks", 4));
        check("a material list counts paint as planks", HutRules.paidWith(need).equals(java.util.Map.of("minecraft:oak_planks", 14)));
        check("and the stores' shortfall says planks", HutRules.missing(need, java.util.Map.of("minecraft:oak_planks", 9)).equals(java.util.Map.of("minecraft:oak_planks", 5)));
        for (HutKind k : HutKind.values()) {
            check(k.title() + (k.small() ? " has one style" : " has three styles"), k.styles().size() == (k.small() ? 1 : 3)
                    && k.style(0).blueprint().equals(k.blueprint()));
            check(k.title() + ": out-of-range styles fall back to the first", k.style(7).equals(k.style(0)) && k.style(-1).equals(k.style(0)));
        }
    }

    static Genome slowArmless() {
        return CoreTests.genome(List.of(CoreTests.place("primordia:leg_stout", 0.5, 90, 1.0, true)));
    }

    static Genome fastArmed() {
        return CoreTests.genome(List.of(CoreTests.place("primordia:leg_fast", 0.2, 90, 1.0, true),
                CoreTests.place("primordia:leg_fast", 0.8, 90, 1.0, true),
                CoreTests.place("primordia:arm_grasper", 0.7, 90, 1.0, true)));
    }

    static Genome fighter() {
        return CoreTests.genome(List.of(CoreTests.place("primordia:leg_stout", 0.5, 90, 1.0, true),
                CoreTests.place("primordia:mouth_crusher", 1.0, 0, 1.5, false),
                CoreTests.place("primordia:arm_claw", 0.7, 90, 1.5, true),
                CoreTests.place("primordia:spikes_back", 0.5, 0, 1.5, false)));
    }

    static Map<String, Double> skills(Genome g) {
        return RoleSkills.skills(RoleSkills.DEFAULTS, RoleSkills.features(g, CoreTests.PARTS));
    }

    static void skills() {
        for (Genome g : List.of(slowArmless(), fastArmed(), fighter()))
            for (double s : skills(g).values()) check("skill stays within 0.5 to 1.5", s >= 0.5 && s <= 1.5);
        check("a fast, armed body gathers better than a slow, armless one",
                skills(fastArmed()).get(Roles.GATHERER) > skills(slowArmless()).get(Roles.GATHERER));
        check("a fighter hunts better than a plain body", skills(fighter()).get(Roles.HUNTER) > skills(slowArmless()).get(Roles.HUNTER));
        check("a fighter guards better than a plain body", skills(fighter()).get(Roles.GUARD) > skills(slowArmless()).get(Roles.GUARD));
        check("arms make a builder", RoleSkills.hasArms(RoleSkills.features(fastArmed(), CoreTests.PARTS))
                && !RoleSkills.hasArms(RoleSkills.features(slowArmless(), CoreTests.PARTS)));
        // The JSON weights apply: a role weighted only on attack follows attack.
        var onlyAttack = Map.of(Roles.GATHERER, new RoleSkills.Weights(0, Map.of("attack", 1.0)));
        var f = RoleSkills.features(fighter(), CoreTests.PARTS);
        check("JSON weights replace the defaults", RoleSkills.skills(onlyAttack, f).get(Roles.GATHERER) == RoleSkills.skill(onlyAttack.get(Roles.GATHERER), f)
                && RoleSkills.skills(onlyAttack, f).get(Roles.GATHERER) > skills(fighter()).get(Roles.GATHERER));
        check("missing roles fall back to the defaults", RoleSkills.skills(onlyAttack, f).get(Roles.GUARD).equals(skills(fighter()).get(Roles.GUARD)));
        check("no body gives plain skills", RoleSkills.features(null, CoreTests.PARTS).isEmpty());
        check("a companion's skill comes from its own body", !skills(fighter()).equals(skills(slowArmless())));
    }

    static void unlocks() {
        Unlocks herb = new Unlocks(Diet.HERBIVORE, 0, 0);
        check("gatherers and builders always", herb.unlocked(Roles.GATHERER) && herb.unlocked(Roles.BUILDER));
        check("herbivores can't hunt", !herb.unlocked(Roles.HUNTER) && new Unlocks(Diet.OMNIVORE, 0, 0).unlocked(Roles.HUNTER));
        check("guards need a Watch Post", !herb.unlocked(Roles.GUARD) && new Unlocks(Diet.HERBIVORE, 1, 0).unlocked(Roles.GUARD));
        check("traders need a Larder", !herb.unlocked(Roles.TRADER) && new Unlocks(Diet.HERBIVORE, 0, 1).unlocked(Roles.TRADER));
        check("locked rows have a hint", !herb.hint(Roles.GUARD).isEmpty() && herb.hint(Roles.GATHERER).isEmpty());
    }

    static Member member(String role, boolean arms, double gather, double build) {
        return new Member(UUID.randomUUID(), role, Map.of(Roles.GATHERER, gather, Roles.BUILDER, build), arms, false);
    }

    static Map<UUID, String> assign(List<Member> all, Map<String, Integer> targets, Unlocks u) {
        return dev.primordia.core.job.Allocation.assign(all, targets, Map.of(), List.of(), u);
    }

    static void assignment() {
        Unlocks u = new Unlocks(Diet.OMNIVORE, 1, 0);
        Map<String, Integer> targets = Map.of(Roles.GATHERER, 2, Roles.BUILDER, 1);
        List<Member> all = new ArrayList<>();
        Member a = member(Roles.IDLE, true, 1.0, 1.4);
        Member b = member(Roles.GATHERER, true, 1.0, 1.0);
        all.add(a);
        all.add(b);
        // The best builder body takes the one builder seat; the other member gathers.
        Map<String, Integer> oneEach = Map.of(Roles.GATHERER, 1, Roles.BUILDER, 1);
        check("the best body gets the job", assign(all, oneEach, u).get(a.id()).equals(Roles.BUILDER)
                && assign(all, oneEach, u).get(b.id()).equals(Roles.GATHERER));
        check("short of members, the jobs first in the order fill", assign(all, targets, u).values().stream().allMatch(Roles.GATHERER::equals));
        check("locked jobs get no one", assign(all, Map.of(Roles.TRADER, 3), u).get(a.id()).equals(Roles.IDLE));
        Member armless = member(Roles.IDLE, false, 1.0, 1.5);
        check("companions build only with arm parts", assign(List.of(armless), Map.of(Roles.BUILDER, 1), u).get(armless.id()).equals(Roles.IDLE));
        Member armlessKin = new Member(UUID.randomUUID(), Roles.IDLE, Map.of(), false, true);
        check("kin can always build", assign(List.of(armlessKin), Map.of(Roles.BUILDER, 1), u).get(armlessKin.id()).equals(Roles.BUILDER));
        check("a met target keeps its member", assign(all, Map.of(Roles.GATHERER, 1), u).get(b.id()).equals(Roles.GATHERER)
                && assign(all, Map.of(Roles.GATHERER, 1), u).get(a.id()).equals(Roles.IDLE));
        check("targets clamp to the cap", RoleAssignment.clampTarget(20, 12) == 12 && RoleAssignment.clampTarget(-1, 12) == 0);
        check("herbivores start with no hunters", RoleAssignment.defaultTargets(Diet.HERBIVORE).get(Roles.HUNTER) == 0);
    }

    static void orders() {
        check("orders cycle Work, Follow, Hold", TribeOrder.WORK.next() == TribeOrder.FOLLOW && TribeOrder.FOLLOW.next() == TribeOrder.HOLD
                && TribeOrder.HOLD.next() == TribeOrder.WORK);
        check("orders parse with Work as default", TribeOrder.parse("hold") == TribeOrder.HOLD && TribeOrder.parse("DEFEND") == TribeOrder.HOLD && TribeOrder.parse("RALLY") == TribeOrder.FOLLOW && TribeOrder.parse("?") == TribeOrder.WORK);
        TribeWork w = TribeWork.fresh(UUID.randomUUID(), Diet.HERBIVORE);
        check("a new tribe works", w.order() == TribeOrder.WORK);
        check("targets change one at a time", w.withTarget(Roles.GUARD, 3).target(Roles.GUARD) == 3
                && w.withTarget(Roles.GUARD, 3).target(Roles.GATHERER) == w.target(Roles.GATHERER));
    }

    /** Tribe playtest, Dec 2026: a gatherer too wide for a gap gives the spot up instead of walking at it forever. */
    static void stuckWalks() {
        var walk = new dev.primordia.core.tribe.TribeWorkRules.Progress();
        boolean stuck = false;
        for (int tick = 0; tick < 200 && !stuck; tick++) stuck = walk.stuck(20 - tick * 0.1);
        check("a walk that keeps closing in is never stuck", !stuck);
        walk.reset();
        int gaveUpAt = -1;
        for (int tick = 0; tick < 400 && gaveUpAt < 0; tick++) if (walk.stuck(6 + (tick % 2) * 0.2)) gaveUpAt = tick;
        check("pacing on the spot gives up after about 5 s, was " + gaveUpAt,
                gaveUpAt > 0 && gaveUpAt <= dev.primordia.core.tribe.TribeWorkRules.GIVE_UP_TICKS + 2);
        check("a wide body works a spot from farther back", dev.primordia.core.tribe.TribeWorkRules.reach(2.0, 3.0) == 3.5
                && dev.primordia.core.tribe.TribeWorkRules.reach(2.0, 0.6) < 2.5);
    }

    static void numbers() {
        check("skill 1.5 works three times as fast as 0.5", TribeWorkRules.ticksFor(60, 0.5) == 3 * TribeWorkRules.ticksFor(60, 1.5));
        check("omnivores get 80%", TribeWorkRules.yield(10, 1.0, true) == 8 && TribeWorkRules.yield(10, 1.0, false) == 10);
        check("breeding floor keeps 2", !TribeWorkRules.aboveBreedingFloor(2) && TribeWorkRules.aboveBreedingFloor(3));
    }

    static void huts() {
        hutPaintAndStyles();
        List<HutPlan> none = List.of();
        check("a Den can be planned with food", HutRules.planRefusal(none, HutKind.DEN, HutKind.DEN.food()).isEmpty()
                && HutRules.planRefusal(none, HutKind.DEN, HutKind.DEN.food() - 1).isPresent());
        check("not without the food", HutRules.planRefusal(none, HutKind.DEN, 59).get() == HutRules.Refusal.NO_FOOD);
        check("wood and stone each take a quarter off a hut", HutRules.helpItems(HutKind.DEN) == 16 && HutRules.helpItems(HutKind.WATCH_POST) == 8 && HutRules.helpItems(HutKind.LARDER) == 12
                && HutRules.off(HutKind.DEN, 0) == 0 && HutRules.off(HutKind.DEN, HutRules.LOGS) == 30 && HutRules.off(HutKind.DEN, HutRules.LOGS | HutRules.STONE) == 60);
        check("what was put towards a hut is kept while it is raised and mended", new HutPlan(HutKind.DEN, UUID.randomUUID(), false, false, HutRules.STONE).finished().damaged().helped() == HutRules.STONE);
        List<HutPlan> building = List.of(new HutPlan(HutKind.DEN, UUID.randomUUID(), false));
        check("one hut at a time", HutRules.planRefusal(building, HutKind.LARDER, 999).get() == HutRules.Refusal.ONE_AT_A_TIME);
        List<HutPlan> twoDens = List.of(new HutPlan(HutKind.DEN, UUID.randomUUID(), true), new HutPlan(HutKind.DEN, UUID.randomUUID(), true));
        check("two Dens at most", HutRules.planRefusal(twoDens, HutKind.DEN, 999).get() == HutRules.Refusal.AT_LIMIT
                && HutRules.planRefusal(twoDens, HutKind.WATCH_POST, 999).isEmpty());
        check("built counts only finished huts", HutRules.built(building, HutKind.DEN) == 0 && HutRules.built(twoDens, HutKind.DEN) == 2);

        List<int[]> cells = List.of(new int[]{0, 0, 0}, new int[]{1, 0, 0});
        check("a clear site in the claim is fine", HutRules.siteRefusal(cells, c -> true, c -> true).isEmpty());
        check("outside the claim is refused", HutRules.siteRefusal(cells, c -> c[0] == 0, c -> true).get() == HutRules.Refusal.OUTSIDE_CLAIM);
        check("a built block is refused", HutRules.siteRefusal(cells, c -> true, c -> c[0] == 0).get() == HutRules.Refusal.BLOCKED);

        var need = Map.of("minecraft:oak_planks", 10, "minecraft:oak_slab", 4, "minecraft:spruce_log", 2);
        check("planks pay for slabs", HutRules.missing(need, Map.of("minecraft:oak_planks", 14, "minecraft:spruce_log", 2)).isEmpty());
        var short_ = HutRules.missing(need, Map.of("minecraft:oak_planks", 12));
        check("what is still missing", short_.get("minecraft:oak_slab") == 2 && short_.get("minecraft:spruce_log") == 2 && !short_.containsKey("minecraft:oak_planks"));
        check("stone slabs aren't cut from planks", HutRules.substitute("minecraft:stone_slab") == null
                && "minecraft:oak_planks".equals(HutRules.substitute("minecraft:oak_fence")));

        TribeWork w = TribeWork.fresh(UUID.randomUUID(), Diet.OMNIVORE);
        UUID post = UUID.randomUUID();
        TribeWork staked = w.withHut(new HutPlan(HutKind.WATCH_POST, post, false));
        check("a staked hut stocks no tools yet", !staked.hasTool(Roles.GUARD) && staked.built(HutKind.WATCH_POST) == 0);
        TribeWork up = staked.withHut(new HutPlan(HutKind.WATCH_POST, post, true));
        check("a finished Watch Post stocks spears and shields", up.hasTool(Roles.GUARD) && up.hasTool(Roles.HUNTER) && !up.hasTool(Roles.TRADER)
                && up.huts().size() == 1);
        check("and unlocks guards", new Unlocks(Diet.OMNIVORE, up.built(HutKind.WATCH_POST), 0).unlocked(Roles.GUARD));
        check("a cancelled hut goes", staked.withoutHut(post).huts().isEmpty());
        check("every role has a tool hut", RoleSkills.ROLES.stream().allMatch(r -> HutKind.stocking(r).isPresent() && !HutKind.toolOf(r).isEmpty()));
        check("tribes start with a tool by diet (Spore)", TribeWork.fresh(UUID.randomUUID(), Diet.CARNIVORE).hasTool(Roles.HUNTER)
                && TribeWork.fresh(UUID.randomUUID(), Diet.HERBIVORE).hasTool(Roles.GATHERER)
                && w.hasTool(Roles.BUILDER) && !w.hasTool(Roles.GATHERER) && !w.hasTool(Roles.HUNTER));
        check("every starting tool is for a role the diet unlocks", java.util.Arrays.stream(Diet.values())
                .allMatch(d -> new Unlocks(d, 0, 0).unlocked(HutKind.startingRole(d))));
        check("old saves start with none", !new TribeWork(UUID.randomUUID(), Map.of(), TribeOrder.WORK, List.of()).hasTool(Roles.GATHERER));
        check("hut ids parse", HutKind.parse("primordia:watch_post").orElseThrow() == HutKind.WATCH_POST && HutKind.parse("x").isEmpty());

        var t = TribeTests.fresh(100);
        var den = t.withHutFinished(HutKind.DEN);
        check("a Den raises the cap and counts for the claim", den.cap(14) == 10 && den.finishedHuts() == 1 && den.larders() == 0);
        check("a Larder raises the food cap", t.withHutFinished(HutKind.LARDER).foodCap() == 600);
        check("food is spent, never below 0", t.spendFood(60).food() == 40 && t.spendFood(999).food() == 0);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
