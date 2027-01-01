package dev.primordia.core;

import dev.primordia.core.civ.hero.CaptainRules;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.ErrandTuning;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroBook;
import dev.primordia.core.civ.hero.HeroErrand;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroHeart.Temper;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.TownName.Deed;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillBook;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.core.CivTests.check;

/** Heroes: what they learn, choose and give ({@link HeroRules}). Run by {@link CivTests}. */
final class HeroTests {
    private HeroTests() {}

    private static final UUID PLAYER = new UUID(7, 1);

    static void run() {
        errands();
        sheets();
        points();
        scouting();
        growing();
        learning();
        choices();
        pace();
        howMany();
        caps();
        book();
        mending();
        forHire();
        duties();
        captains();
        wits();
        hearts();
    }

    private static Hero hero(int n) {
        return Hero.named(new UUID(8, n), PLAYER, Hero.Kind.COMPANION, "Pip");
    }

    private static Hero at(int level, Skill... skills) {
        Hero h = hero(1);
        for (Skill s : skills) h = h.withSkill(s, level);
        return h;
    }

    /** One with every skill at the top, who took whichever of each two adds most to something. */
    private static Hero best(Boon g) {
        Hero h = at(Skill.TOP, Skill.values());
        for (Talent t : Talent.values()) if (t.gives == g) h = HeroRules.choose(h, Skill.CLAWS, t).orElse(h);
        return h;
    }

    /** One sheet for a player and for a hero, and what an older world knew put on it. */
    private static void sheets() {
        check("fifteen skills, three to an attribute", Skill.values().length == 15 && java.util.Arrays.stream(Skill.Attribute.values()).allMatch(a -> java.util.Arrays.stream(Skill.values()).filter(s -> s.attribute == a).count() == 3));
        check("seven open as a creature, eleven in a tribe", opens(dev.primordia.core.stage.Stage.CREATURE) == 7 && opens(dev.primordia.core.stage.Stage.TRIBE) == 4 && opens(dev.primordia.core.stage.Stage.CIVILIZATION) == 4);
        Sheet odd = Sheet.NONE.with(Skill.CLAWS, Double.NaN).with(Skill.TAIL, -4).with(Skill.SHOOTING, 1e12);
        check("numbers that are none are put right", odd.skills().equals(java.util.Map.of(Skill.SHOOTING, 300.0)));
        SkillBook had = SkillBook.EMPTY.with(PLAYER, s -> s.with(Skill.TRADING, 90)), now = had.adopt(Skill.TRADING, java.util.Map.of(PLAYER, 75.0, new UUID(1, 1), 150.0)).adopt(Skill.CARVING, java.util.Map.of(PLAYER, 12.0));
        check("what is brought in never lowers a skill", now.of(PLAYER).value(Skill.TRADING) == 90 && now.of(PLAYER).value(Skill.CARVING) == 12 && now.of(new UUID(1, 1)).level(Skill.TRADING) == 150);
        check("and bringing it in again changes nothing", now.adopt(Skill.CARVING, java.util.Map.of(PLAYER, 12.0)).equals(now));
        check("an older world's profit is as much Trading as its rank was", TradeRank.skill(0) == 0 && TradeRank.skill(500) == 75 && TradeRank.skill(1_500) == 112.5 && TradeRank.skill(2_500) == 150 && TradeRank.skill(6_000) == 225 && TradeRank.skill(12_000) == 300 && TradeRank.skill(1e9) == 300);
        Hero old = new Hero(new UUID(8, 1), PLAYER, Hero.Kind.KIN, "Pip", Sheet.NONE.with(Skill.CLAWS, 30), 90, 0, 0, Duty.NONE, 0, HeroHeart.NONE);
        check("an older world's fighter is as good before their body is seen", old.level(Skill.SHOOTING) == 90 && old.level(Skill.CLAWS) == 90);
        check("and after, with what their body fights with", old.settled(Skill.TAIL).sheet().value(Skill.TAIL) == 90 && old.settled(Skill.TAIL).fought() == 0 && old.settled(Skill.TAIL).level(Skill.CLAWS) == 90 && old.settled(Skill.TAIL).fights(Skill.CLAWS) == Skill.TAIL);
        check("whoever never fought fights as their body does", hero(1).fights(Skill.SHOOTING) == Skill.SHOOTING);
    }

    /** What a point gives and what learning takes ({@link SkillRules}). */
    private static void scouting() {
        check("sight by day, by night and at the top", ScoutRules.sight(0, false, 0) == 96 && ScoutRules.sight(0, true, 0) == 48 && Math.abs(ScoutRules.sight(300, false, 0) - 240) < 1e-9 && ScoutRules.sight(300, false, 9_999) == 480);
        check("a few stay hidden longer, and the woods hide everyone", ScoutRules.shows(100, 1, false) < ScoutRules.shows(100, 100, false) && ScoutRules.shows(100, 100_000, false) == 100 && ScoutRules.shows(100, 100_000, true) == 70);
        check("a hideout is spotted close by and never past the reach", ScoutRules.hideout(100, 0) == 1 && ScoutRules.hideout(100, 120) == 0 && ScoutRules.hideout(100, 60) == 0.75);
        check("many leave tracks more often, and longer; snow covers them", ScoutRules.leavesNone(50) == 0 && ScoutRules.lasts(10, 0, false) < ScoutRules.lasts(100, 0, false) && ScoutRules.lasts(9_999, 1, false) == ScoutRules.LONGEST && ScoutRules.lasts(9_999, 1, true) == ScoutRules.LONGEST / 2);
        check("nobody finds tracks without the skill", !ScoutRules.finds(0, 0, 0, 100, false) && ScoutRules.finds(50, 0, 10, 60, false));
        check("a talent looks further, but teaches nobody to find tracks", !ScoutRules.finds(50, 0, 0, ScoutRules.reach(50) * 1.1, 100, false) && ScoutRules.finds(50, 0.2, 0, ScoutRules.reach(50) * 1.1, 100, false) && !ScoutRules.finds(0, 0.5, 0, 1, 100, false));
        check("old, far, small and at night are harder", !ScoutRules.finds(50, 0, 41, 60, false) && !ScoutRules.finds(50, ScoutRules.LONGEST, 10, 60, false) && !ScoutRules.finds(50, 0, 10, 60, true) && ScoutRules.finds(300, ScoutRules.LONGEST, 100, 20, false));
        check("a fact for each 25 points", !ScoutRules.tells(24, ScoutRules.Fact.SIZE) && ScoutRules.tells(25, ScoutRules.Fact.SIZE) && ScoutRules.tells(250, ScoutRules.Fact.NAME) && !ScoutRules.tells(249, ScoutRules.Fact.NAME));
        boolean within = true;
        for (int v = 0; v <= 300; v += 10) for (long seed = -20; seed < 20; seed++) for (int n = 0; n < 40; n++) {
            int[] a = ScoutRules.about(v, n, seed);
            within &= a[0] >= 0 && a[0] <= n && n <= a[1] && a[1] - a[0] <= 10;
        }
        check("a guess holds the truth, and the top knows it", within && ScoutRules.about(300, 17, 5)[0] == 17 && ScoutRules.about(300, 17, 5)[1] == 17 && ScoutRules.about(0, 17, 5)[1] - ScoutRules.about(0, 17, 5)[0] == 10);
        check("a lord's track teaches more than a friend's, and standing still nothing", ScoutRules.found(0, 30, ScoutRules.LORD) == 10 * ScoutRules.found(0, 30, 1) && ScoutRules.travelled(0.1, 20, false) == 0 && ScoutRules.travelled(4.3, 30, true) > ScoutRules.travelled(4.3, 30, false));
    }

    private static void points() {
        check("a point costs 30, then 10 and its number more", SkillRules.experience(1) == 30 && SkillRules.experience(2) == 71 && Math.abs(SkillRules.experience(100) - 219_150) < 1 && SkillRules.experience(300) > 4.9e6);
        Sheet s = SkillRules.learnt(Sheet.NONE, Skill.CLAWS, 100_000, true, 4);
        check("Minecraft's ways fill half a day", s.today().of(Skill.CLAWS, 4) == SkillRules.DAY_MINECRAFT && SkillRules.learnt(s, Skill.CLAWS, 50, true, 4).equals(s));
        Sheet full = SkillRules.learnt(s, Skill.CLAWS, 100_000, false, 4);
        check("and the mod's own the rest", full.today().of(Skill.CLAWS, 4) == SkillRules.DAY && full.today().minecraft(Skill.CLAWS, 4) == SkillRules.DAY_MINECRAFT && full.value(Skill.CLAWS) > s.value(Skill.CLAWS));
        Sheet own = SkillRules.learnt(Sheet.NONE, Skill.CLAWS, 100_000, false, 4);
        check("a day the mod filled leaves nothing to Minecraft's", SkillRules.learnt(own, Skill.CLAWS, 50, true, 4).equals(own));
        check("a sheet last taught on a later day, as in a world from when sleep moved it on, learns afresh", SkillRules.learnt(full, Skill.CLAWS, 50, true, 2).today().of(Skill.CLAWS, 2) == 50);
        check("the next day teaches again, each skill by itself", SkillRules.learnt(full, Skill.CLAWS, 50, true, 5).today().of(Skill.CLAWS, 5) == 50 && SkillRules.learnt(full, Skill.TAIL, 50, false, 4).today().of(Skill.CLAWS, 4) == SkillRules.DAY);
        check("the top is the top, though it still counts to the level", SkillRules.learnt(Sheet.NONE.with(Skill.TAIL, 300), Skill.TAIL, 50, false, 1).value(Skill.TAIL) == 300);
        check("what 300 gives", Math.abs(SkillRules.damage(Skill.CLAWS, 300) - 0.45) < 1e-9 && Math.abs(SkillRules.damage(Skill.SHOOTING, 300) - 0.33) < 1e-9 && SkillRules.damage(Skill.RUNNING, 300) == 0 && SkillRules.pace(300) < 0.2 && Math.abs(SkillRules.evade(300) - 0.7) < 1e-9 && SkillRules.heavy(0) == 1);
        check("what 300 gives a party", HeroRules.points(x -> 300, Boon.TROOPS) == 75 && Math.abs(HeroRules.points(x -> 300, Boon.MORALE) - 30) < 1e-9 && Math.abs(HeroRules.points(x -> 300, Boon.MEND) - 3) < 1e-9
                && HeroRules.points(x -> 3, Boon.TROOPS) == 0 && HeroRules.points(x -> 300, Boon.HIRE) == 0 && SkillRules.mining(300) < 0.2 && Math.abs(SkillRules.standing(300) - 1.5) < 1e-9);
        check("twenty deals with villagers are a day of them", 20 * SkillRules.VILLAGER == SkillRules.DAY_MINECRAFT);
        check("more is learnt from afar and when hunted", SkillRules.blow(5, 32) > SkillRules.blow(5, 0) && SkillRules.ran(10, true) > SkillRules.ran(10, false));
    }

    /** Levels, attributes, focus and what the past gives ({@link Growth}). */
    private static void growing() {
        Growth none = Growth.NONE;
        check("Bannerlord's sum: 1.8 times the pace at the start and 10 times at the most", none.rate(Skill.CLAWS, 0) == Growth.PACE * 1.8 && most().rate(Skill.CLAWS, 0) == Growth.PACE * 10);
        check("and its limits", none.limit(Skill.CLAWS) == 10 && none.stops(Skill.CLAWS) == 18 && most().limit(Skill.CLAWS) == 240 && most().stops(Skill.CLAWS) == 300);
        check("past the limit it slows, and stops where it says", none.rate(Skill.CLAWS, 11) < none.rate(Skill.CLAWS, 10) && SkillRules.after(none, Skill.CLAWS, 0, 1e9) == Math.ceil(SkillRules.after(none, Skill.CLAWS, 0, 1e9)) && most().rate(Skill.CLAWS, 299) > 0 && SkillRules.after(most(), Skill.CLAWS, 0, 1e9) == 300);
        boolean stops = true, same = true;
        for (int a = 0; a <= 8; a++) for (int f = 0; f <= 5; f++) {
            Growth g = new Growth(0, java.util.Map.of(Skill.Attribute.WITS, a), java.util.Map.of(Skill.HEALING, f), Set.of(), false);
            stops &= Sheet.level(SkillRules.after(g, Skill.HEALING, 0, 1e9)) == g.stops(Skill.HEALING);
            double once = SkillRules.after(g, Skill.HEALING, 0, 5_000), often = 0;
            for (int i = 0; i < 500; i++) often = SkillRules.after(g, Skill.HEALING, often, 10);
            same &= Math.abs(once - often) < 1e-6;
        }
        check("every sheet stops where the page says", stops);
        check("a lot at once teaches as much as a little often", same);
        check("a level begins at its experience", none.level() == 1 && none.withRaw(Growth.needs(2)).level() == 2 && none.withRaw(Growth.needs(30) - 1).level() == 29 && none.withRaw(1e12).level() == Growth.TOP && none.withRaw(1e12).next() == 1);
        Growth top = none.withRaw(1e12);
        for (String s : List.of("a", "b", "c", "d")) top = top.given(s, java.util.Optional.empty());
        check("54 focus and 16 attribute points over the first ten, at the top", top.spareFocus() == 54 && top.spareAttributes() == 16);
        check("one to place at first, and no more than there are", none.spareFocus() == 1 && none.place(Skill.CLAWS).place(Skill.CLAWS).focus(Skill.CLAWS) == 1 && none.place(Skill.Attribute.WITS).equals(none));
        check("no more than five and ten", most().place(Skill.CLAWS).equals(most()) && most().place(Skill.Attribute.STRENGTH).equals(most()));
        boolean all = true;
        for (String s : dev.primordia.core.voyage.Philosophy.STAGES) for (Path p : Path.values()) all &= Growth.past(s, p, Skill.TAIL).isPresent() == (p != Path.NONE);
        check("the Tide Pool's attribute has a skill open in Creature, on each path", java.util.stream.Stream.of(Path.PEACEFUL, Path.MIDDLE, Path.AGGRESSIVE)
                .map(x -> Growth.past(dev.primordia.core.stage.Stage.TIDE_POOL, x, Skill.CLAWS).orElseThrow().attribute())
                .allMatch(a -> java.util.Arrays.stream(Skill.values()).anyMatch(k -> k.attribute == a && k.opens.equals(dev.primordia.core.stage.Stage.CREATURE))));
        check("each stage gives something on each path, and a skipped one what you like", all && Growth.past(dev.primordia.core.stage.Stage.CREATURE, Path.AGGRESSIVE, Skill.TAIL).orElseThrow().focus() == Skill.TAIL);
        Growth gift = none.given("x", java.util.Optional.of(new Growth.Gift(Skill.Attribute.WITS, Skill.HEALING)));
        check("a gift comes once, and is no point to place", gift.focus(Skill.HEALING) == 1 && gift.attribute(Skill.Attribute.WITS) == 3 && gift.spareFocus() == 1 && gift.spareAttributes() == 0 && gift.given("x", java.util.Optional.empty()).equals(gift));
        Hero h = HeroRules.grown(hero(1).withSkill(Skill.LEADING, 90).withSkill(Skill.HEALING, 45), Skill.TAIL);
        Growth g = h.sheet().growth();
        check("a hero places all of theirs, most toward what they do best: " + g, g.spareFocus() == 0 && g.spareAttributes() == 0 && g.level() > 1 && g.focus(Skill.LEADING) >= g.focus(Skill.HEALING) && g.focus(Skill.HEALING) >= g.focus(Skill.TRADING) && g.focus(Skill.TAIL) > 0 && HeroRules.grown(h, Skill.TAIL).equals(h) && !HeroRules.grows(h));
        check("and can go on learning what they know", g.limit(Skill.LEADING) >= 90);
        check("everything counts twice where the server says so", Math.abs(SkillRules.learnt(Sheet.NONE, Skill.CLAWS, 100, false, 1, 2).growth().raw() - 200) < 1e-9 && SkillRules.learnt(Sheet.NONE, Skill.CLAWS, 100, false, 1, 2).today().of(Skill.CLAWS, 1) == 100);
    }

    private static Growth most() {
        return new Growth(0, java.util.Map.of(Skill.Attribute.STRENGTH, 99), java.util.Map.of(Skill.CLAWS, 99), Set.of(), false);
    }

    private static long opens(String stage) {
        return java.util.Arrays.stream(Skill.values()).filter(s -> s.opens.equals(stage)).count();
    }

    private static void learning() {
        check("a hero starts at 0", hero(1).level(Skill.LEADING) == 0);
        check("nothing goes past the top", at(300, Skill.TAIL).withSkill(Skill.TAIL, 1e9).value(Skill.TAIL) == 300 && HeroRules.learnt(at(300, Skill.TAIL), Skill.TAIL, 100, 1, 1).value(Skill.TAIL) == 300);
        check("a bigger party teaches more, up to 16", HeroRules.led(0) == 0 && HeroRules.led(8) == HeroRules.DAY / 2 && HeroRules.led(16) == HeroRules.DAY && HeroRules.led(64) == HeroRules.DAY);
    }

    /** The plan's aim for the end of Civilization: near level 30, two or three skills near 200 and several near 100, whatever somebody cares for. */
    private static void pace() {
        for (SkillPaceSim.Style s : SkillPaceSim.Style.values()) {
            var runs = java.util.stream.IntStream.range(0, 20).mapToObj(i -> SkillPaceSim.run(s, i)).toList();
            java.util.function.ToDoubleFunction<java.util.function.ToIntFunction<SkillPaceSim.Run>> mean = of -> runs.stream().mapToInt(of).average().orElseThrow();
            double level = mean.applyAsDouble(r -> r.sheet().growth().level()), first = mean.applyAsDouble(r -> r.best().get(0)), second = mean.applyAsDouble(r -> r.best().get(1)),
                    sixth = mean.applyAsDouble(r -> r.best().get(5));
            String all = s + ": level " + level + ", " + first + ", " + second + ", " + sixth;
            check("near level 30 by the end of Civilization: " + all, level >= 27 && level <= 32);
            check("two skills near 200, and none at the top: " + all, first >= 190 && first <= 260 && second >= 155);
            check("and several near 100: " + all, sixth >= 90 && sixth <= 140);
            check("the first choice of a talent comes within a few days: " + all, runs.stream().allMatch(r -> r.first() >= 2 && r.first() <= 6));
        }
    }

    private static void choices() {
        Set<String> ids = new HashSet<>();
        for (Talent t : Talent.values()) ids.add(t.id());
        check("each talent has a name of its own and gives something, or is a technique", ids.size() == Talent.values().length && java.util.Arrays.stream(Talent.values()).allMatch(t -> (t.technique() ? t.amount == 0 : t.amount > 0) && t.amount <= t.gives.most && Talent.LEVELS.contains(t.at)));
        boolean whole = true;
        for (Skill s : Skill.values()) for (int at : Talent.LEVELS) whole &= Talent.offers(s, at).size() == (at == 300 ? 1 : 2);
        check("eleven a skill: two at each fifty points, and one at the top", whole);
        boolean apart = true;
        for (Skill s : Skill.values()) for (int at : Talent.LEVELS) if (Talent.offers(s, at).size() == 2) apart &= Talent.offers(s, at).get(0).gives != Talent.offers(s, at).get(1).gives;
        check("no choice is between more and less of the same", apart);
        check("nothing to choose at 49", HeroRules.open(at(49, Skill.LEADING), Skill.CLAWS).isEmpty() && HeroRules.choose(at(149, Skill.LEADING), Skill.CLAWS, Talent.MORE_TENTS).isEmpty());
        Hero h = HeroRules.choose(at(150, Skill.LEADING), Skill.CLAWS, Talent.MORE_TENTS).orElseThrow();
        check("one of the two at 150, for good", h.sheet().talents().equals(Set.of(Talent.MORE_TENTS)) && HeroRules.open(h, Skill.CLAWS).size() == 2 && HeroRules.choose(h, Skill.CLAWS, Talent.FIRST_IN_LINE).isEmpty() && HeroRules.choose(h, Skill.CLAWS, Talent.MORE_TENTS).isEmpty());
        check("not another skill's", HeroRules.choose(at(150, Skill.LEADING), Skill.CLAWS, Talent.HAGGLER).isEmpty());
        check("what waits below still waits at the top", HeroRules.open(at(300, Skill.LEADING), Skill.CLAWS).size() == 6);
        check("a level opens a choice once", TalentRules.opens(Skill.LEADING, 49, 50) && !TalentRules.opens(Skill.LEADING, 50, 99) && TalentRules.opens(Skill.LEADING, 20, 140));
        check("a talent stays when the sheet changes", h.withSkill(Skill.LEADING, 10).sheet().learnt(Skill.LEADING, 11, 5, 1).with(dev.primordia.core.skill.Growth.NONE.withRaw(5)).talents().equals(Set.of(Talent.MORE_TENTS)));
        Hero learner = at(200, Skill.LEADING).with(at(200, Skill.LEADING).sheet().with(dev.primordia.core.skill.Growth.NONE.withRaw(1).withByHand(true)));
        check("a lesson shared is a tenth more", Math.abs(raw(HeroRules.choose(learner, Skill.CLAWS, Talent.SHARED_LESSONS).orElseThrow()) - 1 - 1.1 * (raw(learner) - 1)) < 1e-9);
        Hero clawed = HeroRules.choose(at(150, Skill.CLAWS), Skill.CLAWS, Talent.HARD_HITTER).orElseThrow().withSkill(Skill.TAIL, 160);
        check("a hero whose body changed keeps what they chose, and it stands for the new way's", HeroRules.choose(clawed, Skill.TAIL, Talent.WEDGE).isEmpty()
                && HeroRules.choose(clawed, Skill.TAIL, Talent.SWEEP_AND_GORE).isPresent() && HeroRules.choose(clawed, Skill.TAIL, Talent.CLEAN_KILL).isEmpty());
        check("a player has all three ways", !TalentRules.chosen(Skill.TAIL, 150, false, Set.of(Talent.HARD_HITTER)) && TalentRules.chosen(Skill.CLAWS, 150, false, Set.of(Talent.HARD_HITTER)));
        double strongest = Skill.FIGHTING.stream().mapToDouble(s -> SkillRules.damage(s, 300) + java.util.Arrays.stream(Talent.values()).filter(t -> t.skill == s && t.gives == Boon.DAMAGE).mapToDouble(t -> t.amount).sum()).max().orElseThrow();
        check("no damage talent is lost to the cap of its way of fighting: " + strongest, strongest <= Boon.DAMAGE.most);
        check("a player runs slower than Speed I would, whatever they choose", SkillRules.pace(300) + most(Boon.SPEED) < 0.20);
        for (Boon b : List.of(Boon.SPEED, Boon.TIRELESS, Boon.FOOTING, Boon.EVADE, Boon.PARRY, Boon.CORNERED)) check("nothing a player chooses of " + b + " is lost to its cap",
                java.util.Arrays.stream(Talent.values()).filter(t -> t.gives == b).mapToDouble(t -> t.amount).sum() <= b.most + 1e-9);
        for (Boon b : List.of(Boon.BLOWS, Boon.HOLD, Boon.UNSEEN, Boon.LOOT, Boon.RANSOM, Boon.STANDING, Boon.ANGER, Boon.BOND, Boon.TRACKS, Boon.BLADE, Boon.CRAFT, Boon.STAMINA, Boon.PIECES, Boon.SALVAGE))
            check("skill and talents together lose nothing of " + b + " to its cap", HeroRules.points(s -> 300, b) + java.util.Arrays.stream(Talent.values()).filter(t -> t.gives == b).mapToDouble(t -> t.amount).sum() <= b.most + 1e-9);
        check("a hero learns all that counts for a party or a town", HeroRules.SKILLS.size() == 10 && HeroRules.SKILLS.containsAll(List.of(Skill.TACTICS, Skill.LOOTING, Skill.BEFRIENDING, Skill.BUILDING)) && !HeroRules.SKILLS.contains(Skill.CARVING));
        check("a player digs less than Haste I faster, whatever they choose", dev.primordia.core.skill.SkillRules.mining(300) + most(Boon.DIG) < 0.20);
        check("a keeper always takes something, so nothing pays by going round", TradeRank.cut(0.06, 300) * (1 - most(Boon.BUY)) > 0.02);
    }

    private static double raw(Hero h) { return HeroRules.learnt(h, Skill.LEADING, 1_000, 1, 1).sheet().growth().raw(); }

    /** The most that talents alone can come to. */
    private static double most(Boon b) {
        return TalentRules.gives(java.util.EnumSet.allOf(Talent.class), b);
    }

    private static void howMany() {
        List<Hero> own = new ArrayList<>();
        check("one kin and three companions", HeroRules.room(own, Hero.Kind.KIN, 0) == 1 && HeroRules.room(own, Hero.Kind.COMPANION, 0) == 3);
        for (int i = 0; i < 4; i++) own.add(hero(i));
        check("never less than none, and kin are counted apart", HeroRules.room(own, Hero.Kind.COMPANION, 0) == 0 && HeroRules.room(own, Hero.Kind.KIN, 0) == 1);
        check("a name makes room for one more of each", HeroRules.room(own, Hero.Kind.COMPANION, 1) == 0 && HeroRules.most(Hero.Kind.COMPANION, 1) == 4 && HeroRules.most(Hero.Kind.KIN, 1) == 2);
    }

    /** What the best hero there can be gives stays under what keeps the game even. */
    private static void caps() {
        check("their own blows: 70 in a hundred at most", Math.abs(HeroRules.damage(best(Boon.DAMAGE), false) - 0.70) < 1e-9);
        check("and 20 against another player's side in peace", HeroRules.damage(best(Boon.DAMAGE), true) == 0.20);
        check("recruits: a quarter off at most", HeroRules.gives(best(Boon.HIRE), Boon.HIRE) == 0.25);
        check("pace: 15 in a hundred at most", HeroRules.gives(best(Boon.PACE), Boon.PACE) == 0.15);
        check("troops: 75 for Leading and up to 69 for talents", HeroRules.troops(RosterRules.party(0, false), List.of(best(Boon.TROOPS))) == Math.min(170, RosterRules.party(0, false) + 144));
        check("a party never has more than 170", HeroRules.troops(150, List.of(best(Boon.TROOPS))) == 170 && HeroRules.troops(170, List.of(best(Boon.TROOPS))) == 170);
        Hero one = at(300, Skill.LEADING), other = at(150, Skill.LEADING);
        check("only the best counts, never the sum", HeroRules.best(List.of(one, other, one), Boon.TROOPS) == 75 && HeroRules.best(List.of(), Boon.TROOPS) == 0);
        check("a governor's gifts are for the place, never the party", HeroRules.best(List.of(best(Boon.LOYALTY)), Boon.LOYALTY) == 0 && HeroRules.gives(best(Boon.LOYALTY), Boon.LOYALTY) == 6);
    }

    private static void book() {
        HeroBook b = HeroBook.EMPTY.with(hero(1)).with(hero(2));
        check("in the order they came", b.of(PLAYER).stream().map(Hero::id).toList().equals(List.of(new UUID(8, 1), new UUID(8, 2))) && b.of(new UUID(7, 2)).isEmpty());
        check("the same hero again changes nothing", b.with(hero(1)) == b && b.without(new UUID(8, 9)) == b);
        HeroBook named = b.change(new UUID(8, 1), h -> h.called("Asha"));
        check("a change keeps its place", named.of(PLAYER).getFirst().name().equals("Asha") && named.heroes().size() == 2);
        check("begun once", b.began(PLAYER).begun().contains(PLAYER) && b.began(PLAYER).began(PLAYER).equals(b.began(PLAYER)));
    }

    private static void forHire() {
        boolean two = true, same = true;
        int least = Integer.MAX_VALUE, most = 0;
        for (long i = 0; i < 500; i++) {
            var knows = HeroRules.wanderer(i * 7919, Skill.TAIL);
            two &= knows.skills().size() == 2 && knows.skills().values().stream().allMatch(n -> n >= 30 && n < 150) && knows.value(Skill.CLAWS) == 0;
            same &= knows.equals(HeroRules.wanderer(i * 7919, Skill.TAIL));
            least = Math.min(least, HeroRules.price(knows));
            most = Math.max(most, HeroRules.price(knows));
        }
        check("whoever is for hire knows two skills and no talent, the same each time one looks", two && same);
        check("the better they are the more they ask: " + least + " to " + most, least >= 350 && most <= 475 && least < most);
        check("another comes each week", HeroRules.time(6) == 0 && HeroRules.time(7) == 1);
        check("and the page counts the days until then", HeroRules.left(0) == 7 && HeroRules.left(6) == 1 && HeroRules.left(7) == 7);
        check("the better of the two skills comes first", HeroRules.known(Sheet.NONE.with(Skill.BUILDING, 36).with(Skill.TACTICS, 60)).equals(List.of(Skill.TACTICS, Skill.BUILDING)));
        check("more is paid for goods, but not for what was bought there that day", HeroRules.bonus(1_000, 0, 0.15) == 150 && HeroRules.bonus(1_000, 1_000, 0.15) == 0 && HeroRules.bonus(1_000, 600, 0.10) == 40);
        Hero h = HeroRules.learnt(HeroRules.learnt(hero(1), Skill.LEADING, 400, 3, 1), Skill.LEADING, 300, 3, 1);
        check("what a day taught is counted for that day only", h.sheet().growth().raw() == 700 && h.sheet().today().of(Skill.LEADING, 3) == 700 && h.sheet().today().of(Skill.LEADING, 4) == 0);
    }

    private static void mending() {
        int plain = RosterRules.mends(false, 0), helped = RosterRules.mends(false, 0.5);
        check("a hero who heals mends more of the hurt: " + plain + " and " + helped, plain == 5 && helped == 8);
    }

    private static void duties() {
        List<Duty> all = List.of(Duty.FOLLOW, Duty.guard(-30_000, 12), Duty.of(Duty.Kind.PATROL, new UUID(3, 4)), Duty.of(Duty.Kind.ESCORT, new UUID(-5, 6)), Duty.of(Duty.Kind.GOVERN, new UUID(1, 2)));
        check("a duty is asked for as it is, in 64 letters", all.stream().allMatch(d -> Duty.asked(d.asked()).equals(java.util.Optional.of(d)) && d.asked().length() <= 64));
        check("nonsense asks for nothing", java.util.stream.Stream.of("", "guard", "guard:1", "guard:a,b", "patrol:x", "lead", "guard:99999999999,1").allMatch(x -> Duty.asked(x).isEmpty()));
        check("who governs leads no party", !Duty.Kind.GOVERN.leads() && !Duty.Kind.NONE.leads() && Duty.Kind.GUARD.leads());
        HeroBook b = HeroBook.EMPTY.with(hero(1)).change(new UUID(8, 1), h -> h.on(Duty.FOLLOW));
        check("a hero keeps a duty through all else that changes", HeroRules.learnt(b.of(PLAYER).getFirst(), Skill.LEADING, 10, 1, 1).called("Asha").duty().equals(Duty.FOLLOW));
    }

    private static PartyWits.Other other(double x, double strength, double pace, boolean comes) {
        return new PartyWits.Other(java.util.UUID.randomUUID(), x, 0, strength, pace, comes);
    }

    private static PartyWits.Act wits(PartyWits.Other own, List<PartyWits.Other> friends, boolean runs, PartyWits.Other... foes) {
        return PartyWits.decide(own, friends, friends, List.of(foes), own.x(), own.z(), CaptainRules.KEEPS, runs, false);
    }

    /** What a captain makes of armies near them, as Bannerlord's lords do. */
    private static void wits() {
        var own = other(0, 100, 4.3, false);
        var none = List.<PartyWits.Other>of();
        check("nobody near, nothing to do", wits(own, none, true).what() == PartyWits.What.CARRY_ON);
        check("a weaker one who comes here is met", wits(own, none, true, other(100, 60, 4.3, true)).what() == PartyWits.What.ATTACK);
        check("one as fast who goes elsewhere is let go", wits(own, none, true, other(100, 60, 4.3, false)).what() == PartyWits.What.CARRY_ON);
        check("a slower one is run down", wits(own, none, true, other(100, 60, 3.2, false)).what() == PartyWits.What.ATTACK);
        check("one close by is fought whatever its pace", wits(own, none, true, other(20, 60, 6, false)).what() == PartyWits.What.ATTACK);
        check("nobody goes further than they keep", wits(own, none, true, other(CaptainRules.KEEPS + 1, 60, 1, true)).what() == PartyWits.What.CARRY_ON);
        check("equals pass each other by", wits(own, none, true, other(40, 98, 4.3, true)).what() == PartyWits.What.CARRY_ON);
        check("a stronger one far off is none of theirs", wits(own, none, true, other(90, 300, 4.3, true)).what() == PartyWits.What.CARRY_ON);
        check("a stronger one close by is run from", wits(own, none, true, other(40, 200, 4.3, false)).what() == PartyWits.What.FLEE);
        check("unless they go with somebody", wits(own, none, false, other(40, 200, 4.3, false)).what() == PartyWits.What.CARRY_ON);
        check("two who are weaker each, but not together", wits(own, none, true, other(20, 80, 4.3, true), other(30, 80, 4.3, true)).what() == PartyWits.What.FLEE);
        check("a friend beside them tips it", wits(own, List.of(other(-10, 150, 4.3, false)), true, other(20, 200, 4.3, true)).what() == PartyWits.What.ATTACK);
        check("one too far to help doesn't", wits(own, List.of(other(-90, 150, 4.3, false)), true, other(20, 200, 4.3, true)).what() == PartyWits.What.FLEE);
        var prey = other(20, 60, 4.3, true);
        check("one they may not go for is let be, and still run from when stronger", PartyWits.decide(own, none, none, List.of(prey), 0, 0, 72, true, false, 1, f -> false).what() == PartyWits.What.CARRY_ON
                && PartyWits.decide(own, none, none, List.of(other(40, 200, 4.3, false)), 0, 0, 72, true, false, 1, f -> false).what() == PartyWits.What.FLEE);
        check("without nerve nobody is gone for", PartyWits.decide(own, none, none, List.of(prey), 0, 0, 72, true, false, 0, f -> true).what() == PartyWits.What.CARRY_ON);
        check("valour makes bolder, mercy milder, and both only a little", PartyWits.nerve(1, 0) > PartyWits.nerve(0, 0) && PartyWits.nerve(0, 1) < PartyWits.nerve(0, 0) && PartyWits.nerve(1, 0) - PartyWits.nerve(0, 1) < 0.2);
        // Two parties, step by step: whoever the odds and paces, a chase ends or is a fight, and nobody goes to and fro.
        int turns = 0;
        for (double odds = 0.3; odds < 3.5; odds += 0.1) for (double pace = 3; pace < 5.6; pace += 0.2) {
            double a = 0, b = 60;
            PartyWits.What was = PartyWits.What.CARRY_ON;
            int turned = 0;
            for (int i = 0; i < 45 && Math.abs(b - a) > 12; i++) {
                var us = other(a, 100 * odds, 4.3, false);
                var act = PartyWits.decide(us, none, none, List.of(other(b, 100, pace, false)), a, 0, 72, true, was == PartyWits.What.FLEE);
                if (act.what() != PartyWits.What.CARRY_ON && was != PartyWits.What.CARRY_ON && act.what() != was) turned++;
                if (act.what() != PartyWits.What.CARRY_ON) was = act.what();
                double d = Math.signum(b - a);
                a += act.what() == PartyWits.What.ATTACK ? d * 8.6 : act.what() == PartyWits.What.FLEE ? -d * 8.6 : 0;
                b += odds > 1.1 ? d * 2 * pace : odds < 0.9 ? -d * 2 * pace : 0;
            }
            turns = Math.max(turns, turned);
        }
        check("nobody goes to and fro between a chase and a flight: " + turns, turns == 0);
        PartyWits.Other lone = other(100, 200, 3, false), army = new PartyWits.Other(lone.id(), 100, 0, 200, 3, false, PartyWits.looms(4)), me = other(0, 50, 3, false);
        check("an army is run from while a lone party as strong is still let be", PartyWits.decide(me, List.of(), List.of(), List.of(lone), 0, 0, 10, true, false).what() == PartyWits.What.CARRY_ON
                && PartyWits.decide(me, List.of(), List.of(), List.of(army), 0, 0, 10, true, false).what() == PartyWits.What.FLEE);
        check("it is noticed from a quarter further for each who joined, up to twice", PartyWits.looms(0) == 1 && PartyWits.looms(1) == 1.25 && PartyWits.looms(9) == 2);
        check("an army marches past anybody under half its strength", PartyWits.passesBy(100, 49) && !PartyWits.passesBy(100, 50));
        check("strength fades with the way", PartyWits.beside(PartyWits.TOGETHER) == 1 && PartyWits.beside(PartyWits.SEES) == 0 && Math.abs(PartyWits.beside(48) - 0.5) < 1e-9);

        var foe = other(40, 200, 4.3, false);
        double[] home = PartyWits.away(own, List.of(foe), List.of(new double[] {-200, 0}, new double[] {100, 0})), wild = PartyWits.away(own, List.of(foe), List.of(new double[] {100, 0}));
        check("they run home, not past the foe", home[0] == -200 && home[1] == 0);
        check("and with nowhere safe, straight away from it", wild[0] < -PartyWits.SEES + 1 && Math.abs(wild[1]) < 1e-6);
        check("an army is coming to what lies on its way, not to what is behind it", PartyWits.passes(0, 0, 1000, 0, 500, 40) && !PartyWits.passes(0, 0, 1000, 0, 500, 60) && !PartyWits.passes(0, 0, 1000, 0, -100, 0));
        check("a third hurt or half gone is worn, and home until nearly all are well", PartyWits.worn(12, 8, 12) && !PartyWits.worn(12, 9, 12) && PartyWits.worn(5, 5, 11) && !PartyWits.worn(6, 6, 12) && PartyWits.mending(9, 8) && !PartyWits.mending(10, 9));
        check("a garrison keeps half its places filled", PartyWits.spares(20, 24) == 8 && PartyWits.spares(12, 24) == 0 && PartyWits.spares(13, 25) == 0);
        var lost = UnseenFight.of(300, 100, 30, 10, 0.5);
        check("an easy win is cheap: " + lost.own(), lost.won() && lost.own() <= 3 && lost.turned().own() == lost.foes() && !lost.turned().won());
    }

    private static void captains() {
        check("a better fighter fights as a better troop", HeroRules.tier(0) == 1 && HeroRules.tier(74) == 1 && HeroRules.tier(150) == 3 && HeroRules.tier(300) == 5);
        check("they start no fight between equals", !UnseenFight.dares(100, 100) && UnseenFight.dares(111, 100));
        var even = UnseenFight.of(100, 100, 20, 20, 0.5);
        check("equals: luck decides, and it costs both", even.won() && even.own() == 12 && even.foes() == 12 && !UnseenFight.of(100, 100, 20, 20, 0.4).won());
        var easy = UnseenFight.of(300, 60, 30, 6, 0);
        check("a far stronger one loses few: " + easy.own(), easy.won() && easy.own() <= 4 && easy.foes() == 4);
        boolean sane = true;
        for (int own = 0; own <= 64; own += 4) for (int foes = 0; foes <= 64; foes += 4) for (double luck = 0; luck <= 1; luck += 0.25) {
            var f = UnseenFight.of(own * 7, foes * 9, own, foes, luck);
            sane &= f.own() >= 0 && f.own() <= own && f.foes() >= 0 && f.foes() <= foes;
        }
        check("nobody falls who isn't there", sane);
        check("whoever dares wins but for bad luck, and never against twice as many", UnseenFight.of(110, 100, 9, 9, 0.5).won() && !UnseenFight.of(100, 200, 9, 18, 1).won());
        boolean told = true;
        for (double foes = 50; foes <= 200; foes += 1) {
            int wins = 0;
            for (int i = 0; i < 1000; i++) if (UnseenFight.of(100, foes, 9, 9, (i + 0.5) / 1000).won()) wins++;
            told &= Math.abs(wins / 1000.0 - UnseenFight.chance(100, foes)) < 0.002;
        }
        check("what they are told of their chances is so", told && UnseenFight.chance(100, 80) == 1 && UnseenFight.chance(100, 120) == 0 && UnseenFight.chance(0, 1) == 0);
        check("morale is a tenth either way", Math.abs(UnseenFight.strength(100, RosterRules.MORALE) - 100) < 1e-9 && UnseenFight.strength(100, 0) >= 90 - 1e-9 && UnseenFight.strength(100, 100) <= 110 + 1e-9);
        boolean on = true;
        double before = CaptainRules.along(500, 4, 0);
        for (long t = 20; t < 20_000; t += 20) {
            double at = CaptainRules.along(500, 4, t);
            on &= at >= 0 && at <= 500 && Math.abs(at - before) <= 4;
            before = at;
        }
        check("a patrol walks to and fro and never jumps", on && CaptainRules.along(0, 4, 77) == 0);

        Squad s = Squad.levies(new UUID(9, 1), 12, new UUID(9, 2), new Claimant(Claimant.SETTLEMENT, new UUID(9, 3))).withHurt(java.util.Collections.nCopies(6, RosterRules.ROAD));
        PartyDraft d = PartyDraft.road(Roster.NONE.with(s), Roster.NONE, Captives.NONE).with(new PartyDraft.Step(PartyDraft.What.MOVE, true, s.species(), PartyDraft.kind(s), "", 12), 1);
        Squad there = d.other().stacks().getFirst();
        check("handed to a captain on the road, wounds heal no sooner", d.party().isEmpty() && there.size() == 12 && there.fit(1) == s.fit(1) && there.fit(3) == s.fit(3));
    }

    /** What they make of the town's deeds ({@link HeroHeart}). */
    private static void hearts() {
        HeroHeart kind = HeroHeart.of(Temper.KIND), fierce = HeroHeart.of(Temper.FIERCE);
        java.util.Set<Temper> all = new java.util.HashSet<>();
        for (int i = 0; i < 200; i++) all.add(Temper.of(new UUID(i, 31 * i)));
        check("everybody cares for something, and always for the same", all.size() == Temper.values().length && hero(3).heart().temper() == hero(3).heart().temper() && hero(3).heart().feels() == 0);
        boolean both = true;
        for (Temper t : Temper.values()) {
            both &= java.util.Arrays.stream(Deed.values()).anyMatch(d -> t.minds(d) > 0) && java.util.Arrays.stream(Deed.values()).anyMatch(d -> t.minds(d) < 0);
        }
        check("everybody can be pleased and upset", both);
        check("what doesn't concern them changes nothing", kind.did(Deed.BROKE_TREATY, 1, true).equals(kind));
        HeroHeart one = kind.did(Deed.RAIDED_TRIBE, 1, true);
        check("a raid upsets a kind one, and they say so", one.feels() == -16 && one.level() == -1 && one.says().equals(java.util.Optional.of(Deed.RAIDED_TRIBE)) && !one.heard());
        check("a fierce one likes it, and minds mercy but not a small kindness", fierce.did(Deed.RAIDED_TRIBE, 1, true).feels() == 16 && fierce.did(Deed.SPARED_CITY, 1, true).feels() == -30 && fierce.did(Deed.RESCUED, 1, true) == fierce);
        HeroHeart quiet = one.told(1).refused().did(Deed.RAIDED_CITY, 2, true);
        check("they don't speak up every day", quiet.feels() == -32 && quiet.says().isEmpty() && quiet.heard());

        HeroHeart last = quiet.did(Deed.RAIDED_CITY, 3, true).did(Deed.RAIDED_CITY, 3, true);
        check("near the end they always speak, and nobody goes unwarned", last.feels() == -64 && last.level() == -2 && !last.heard() && !last.leaves() && !last.did(Deed.RAIDED_CITY, 9, true).leaves());
        last = last.told(3);
        check("nor on the day they were warned", last.warned() == 3 && !last.did(Deed.RAIDED_CITY, 3, true).leaves());
        HeroHeart goes = last.did(Deed.RAIDED_CITY, 4, true);
        check("after that once more is too much", goes.leaves() && !goes.heard() && goes.says().isPresent());
        check("but kin and friends never leave", !last.did(Deed.RAIDED_CITY, 4, false).leaves());
        check("a promise keeps them, and the next deed breaks it", !goes.promised(4).leaves() && goes.promised(4).did(Deed.RAIDED_CITY, 5, true).leaves() && !goes.promised(4).did(Deed.RAIDED_CITY, 5, true).believes(6));
        check("what they like makes up for it, and wipes the warning", last.did(Deed.SPARED_CITY, 4, true).warned() == HeroHeart.NEVER && last.did(Deed.SPARED_CITY, 4, true).level() == -1);

        HeroHeart poor = HeroHeart.of(Temper.GENEROUS);
        int days = 0;
        for (; poor.level() > -2; days++) poor = poor.dawn(days).did(Deed.UNPAID, days, true).did(Deed.HUNGRY, days, true).told(days);
        check("a town without money and food has over a week before the warning", days >= 9 && days <= 11);
        for (int i = 0; i < 20; i++) poor = poor.did(Deed.UNPAID, days + i, true).told(days + i);
        check("and nobody leaves over that, but over what it chose to do", !poor.leaves() && poor.did(Deed.DEMANDED, days + 30, true).leaves());

        HeroHeart sworn = one.told(1).promised(1);
        check("a promise helps at once and is worse when broken", sworn.feels() == -6 && sworn.says().isEmpty() && sworn.did(Deed.RAIDED_TRIBE, 5, true).feels() == -38 && sworn.did(Deed.RAIDED_TRIBE, 1 + HeroHeart.HOLDS, true).feels() == -22);
        HeroHeart fooled = sworn.did(Deed.RAIDED_TRIBE, 5, true).told(5);
        check("whoever was fooled believes nothing for a while", fooled.promised(6).equals(fooled) && fooled.believes(5 + HeroHeart.HOLDS));
        HeroHeart far = one;
        for (int d = 2; d < 40; d++) far = far.dawn(d);
        check("it wears off, and they stop waiting for an answer", far.feels() == 0 && far.says().isEmpty());
        check("nobody feels more than all", kind.did(Deed.DEVASTATED, 1, true).did(Deed.DEVASTATED, 2, true).feels() == -HeroHeart.MOST);

        Hero h = hero(1).with(new HeroHeart(Temper.KIND, -60, java.util.Optional.empty(), 1, -1, -1, 1, false, true));
        check("one of your own who has had enough helps with nothing, a hired one until they go", !h.helps() && h.withPay(20, 0).helps() && hero(1).helps());
        Hero proud = hero(1).with(new HeroHeart(Temper.KIND, HeroHeart.PROUD, java.util.Optional.empty(), -1, -1, -1, -1, false, true));
        check("a proud one learns faster", HeroRules.learnt(proud, Skill.TRADING, 500, 1, 1).value(Skill.TRADING) > HeroRules.learnt(hero(1), Skill.TRADING, 500, 1, 1).value(Skill.TRADING));
    }

    /** Heroes who are sent to a city ({@link HeroErrand}). */
    private static void errands() {
        check("a hero brings 4 crates, 6 at skill 100 and 8 at 300", HeroErrand.TRADE.worth(0) == 4 && HeroErrand.TRADE.worth(100) == 6 && HeroErrand.TRADE.worth(300) == 8 && HeroErrand.TRADE.worth(200) == 7);
        check("nobody plays as well as you do yourself", HeroErrand.PERFORM.worth(300) < 1 && HeroErrand.PERFORM.worth(50) == 0.55);
        check("a fighter guards better", HeroErrand.KEEP.worth(0) == 3 && HeroErrand.KEEP.worth(300) == 8);
        check("one is out from 2 cities, two from 4 and three from 6", HeroErrand.most(1) == 0 && HeroErrand.most(2) == 1 && HeroErrand.most(3) == 1 && HeroErrand.most(4) == 2 && HeroErrand.most(6) == 3 && HeroErrand.most(30) == 3);
        check("only where the town is disliked does it go wrong", !HeroErrand.cutShort(0, 0) && HeroErrand.cutShort(-1, 0.16) && !HeroErrand.cutShort(-1, 0.17));
        UUID city = new UUID(4, 4);
        boolean all = true;
        for (HeroErrand e : HeroErrand.values()) {
            Duty d = Duty.errand(e, city, 3);
            all &= d.errand().equals(java.util.Optional.of(e)) && !d.kind().leads() && Duty.asked(d.asked()).equals(java.util.Optional.of(Duty.errand(e, city, 0)));
        }
        check("a screen asks for each by its city", all && Duty.NONE.errand().isEmpty() && Duty.of(Duty.Kind.GOVERN, city).errand().isEmpty());
        List<String> problems = new ArrayList<>();
        ErrandTuning t = ErrandTuning.read(java.util.Map.of("errand_days", 5.0, "nonsense", 1.0), problems);
        check("the file's numbers are used, and others are named", t.days() == 5 && t.pay() == ErrandTuning.USUAL.pay() && problems.size() == 1);
    }
}
