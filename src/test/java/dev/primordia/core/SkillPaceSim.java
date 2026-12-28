package dev.primordia.core;

import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.stage.Stage;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * How far somebody's skills come by the end of Civilization. What an act teaches, the daily limit, the points and the curves are the
 * game's own rules. What a person does on a day is a guess, written out below, and the length of each stage is the roadmap's, so this
 * is an estimate and not a measurement of play.
 */
final class SkillPaceSim {
    private SkillPaceSim() {}

    /** Days of 20 minutes: about 8 hours of Creature, 3 of Tribe and 6 of Civilization (ROADMAP.md). */
    static final int CREATURE = 24, TRIBE = 9, CIVILIZATION = 18, DAYS = CREATURE + TRIBE + CIVILIZATION;

    /** Three ways to spend a day. What somebody cares for they do twice as much of, and the rest two thirds as much. */
    enum Style {
        FIGHTER(Path.AGGRESSIVE, Skill.CLAWS, Skill.LEADING, Skill.TACTICS, Skill.EVADING),
        MAKER(Path.MIDDLE, Skill.TRADING, Skill.BUILDING, Skill.CARVING, Skill.PROVIDING),
        FRIEND(Path.PEACEFUL, Skill.BEFRIENDING, Skill.HEALING, Skill.PROVIDING, Skill.SCOUTING);

        final Path path;
        final List<Skill> cares;

        Style(Path path, Skill... cares) {
            this.path = path;
            this.cares = List.of(cares);
        }
    }

    /** {@code first} is the day the first skill came to 50, the first choice of a talent. */
    record Run(Sheet sheet, int first) {
        /** The best skills, the furthest first. */
        List<Integer> best() { return java.util.Arrays.stream(Skill.values()).map(sheet::level).sorted(java.util.Comparator.reverseOrder()).toList(); }
    }

    static Run run(Style style, long seed) {
        Random random = new Random(seed);
        Sheet s = Sheet.NONE;
        int first = -1;
        for (int day = 0; day < DAYS; day++) {
            String stage = day < CREATURE ? Stage.CREATURE : day < CREATURE + TRIBE ? Stage.TRIBE : Stage.CIVILIZATION;
            for (String done : List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE))
                if (Stage.order(done) < Stage.order(stage)) s = s.with(s.growth().given(done, Growth.past(done, style.path, Skill.CLAWS)));
            Map<Skill, double[]> acts = day(stage);
            for (var e : acts.entrySet()) {
                double times = (style.cares.contains(e.getKey()) ? 2 : 2 / 3.0) * (0.5 + random.nextDouble());
                s = SkillRules.learnt(s, e.getKey(), (int) (e.getValue()[0] * times), false, day);
                s = SkillRules.learnt(s, e.getKey(), (int) (e.getValue()[1] * times), true, day);
            }
            Sheet now = s;
            s = s.with(s.growth().placed(acts.keySet(), k -> now.value(k) + (style.cares.contains(k) ? 60 : 0)));
            if (first < 0 && s.skills().values().stream().anyMatch(v -> v >= 50)) first = day + 1;
        }
        return new Run(s, first);
    }

    /** What a day teaches in raw experience: by the mod's own acts, and by Minecraft's. */
    private static Map<Skill, double[]> day(String stage) {
        boolean tribe = !stage.equals(Stage.CREATURE), town = stage.equals(Stage.CIVILIZATION);
        Map<Skill, double[]> day = new EnumMap<>(Skill.class);
        // Health taken from what fights back: eight wild creatures, a raid now and then, and in Civilization a battle every other day.
        day.put(Skill.CLAWS, of(SkillRules.blow(town ? 400 : tribe ? 250 : 180, 0), SkillRules.blow(30, 0)));
        day.put(Skill.RUNNING, of(SkillRules.ran(150, true), SkillRules.ran(1_200, false)));
        day.put(Skill.EVADING, of(6 * SkillRules.SIDESTEPPED + 4 * SkillRules.BRACED + 2 * SkillRules.PARRIED, 0));
        day.put(Skill.SCOUTING, of(town ? 600 : 100, town ? 100 : 300)); // new land early, tracks and the road later
        day.put(Skill.BEFRIENDING, of((town ? 14 : 10) * SkillRules.STANDING, SkillRules.TAMED / 4.0));
        day.put(Skill.BUILDING, of(town ? 1.5 * SkillRules.BUILT : tribe ? 0.7 * SkillRules.BUILT : 0, 10 * SkillRules.ORE + 200 * SkillRules.STONE + (tribe ? 60 * SkillRules.PLACED : 0)));
        if (tribe) {
            day.put(Skill.CARVING, of(4 * 120, 0)); // four points of pieces learnt
            day.put(Skill.PROVIDING, of(SkillRules.fed(town ? 30 : 10), 20 * SkillRules.HARVESTED + SkillRules.BRED + 8 * SkillRules.COOKED));
            day.put(Skill.HEALING, of((town ? 5 : 1) * 150, SkillRules.PET + SkillRules.POTIONS / 4.0));
            day.put(Skill.LEADING, of(town ? HeroRules.led(16) / 2.0 + SkillRules.FOUGHT / 2.0 + 6 * SkillRules.RECRUITED : 4 * SkillRules.RECRUITED, 0));
        }
        if (town) {
            day.put(Skill.TACTICS, of(0.7 * SkillRules.WON, 0));
            day.put(Skill.LOOTING, of(300 * SkillRules.LOOT_MONEY + 5 * SkillRules.CAPTIVE, SkillRules.CHEST / 3.0));
            day.put(Skill.TRADING, of(80 * 12, 0)); // 80 credits of profit
        }
        return day;
    }

    private static double[] of(double own, double minecraft) { return new double[]{own, minecraft}; }

    public static void main(String[] args) {
        for (Style s : Style.values()) for (int i = 0; i < 2; i++) {
            Run r = run(s, i);
            System.out.println(s + ": level " + r.sheet.growth().level() + ", raw " + (int) r.sheet.growth().raw() + ", first 50 on day " + r.first + ", " + r.best() + " " + r.sheet.skills());
        }
    }
}
