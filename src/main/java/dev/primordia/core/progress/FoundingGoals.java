package dev.primordia.core.progress;

import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.core.tribe.TribeRules;

import java.util.ArrayList;
import java.util.List;

/**
 * The step from creature to tribe on the goal tracker: what to gather, craft and place once the creature stage is
 * done, then the tribe's first goals once it is founded. Pure numbers, so the core tests can check them.
 *
 * <p>Spore shows the way to the next stage the whole time and, when it comes, offers it as a choice with a last chance
 * to change the body (Spore wiki, "Creature Stage" and "Tribal Stage"). Primordia's Tribe is entered by an act (placing
 * and using a Totem), so the tracker walks the player through that act one visible step at a time instead of leaving
 * them at "Ready for the Tribe stage".
 */
public final class FoundingGoals {
    private FoundingGoals() {}

    /** The Totem recipe: 3 stripped logs, 2 bone blocks, 2 feathers and a Species Card (data/primordia/recipe/totem.json). */
    public static final int LOGS = 3, BONE_BLOCKS = 2, FEATHERS = 2;

    /**
     * What the tracker needs to know about a player who has finished the creature stage.
     *
     * @param totemPlaced     they placed a Totem that is not founded yet
     * @param affordableParts parts their DNA could buy at the Nest now (the "last changes" nudge)
     */
    public record Prep(boolean hasNest, int strippedLogs, int boneBlocks, int feathers, boolean hasCard,
                       boolean hasTotem, boolean totemPlaced, int dna, int affordableParts) {}

    public static List<Goal> goals(Prep p) {
        List<Goal> out = new ArrayList<>();
        if (!p.hasNest()) out.add(new Goal("Place a Nest: your tribe grows beside it", 0, 0));
        if (p.totemPlaced()) {
            out.add(new Goal("Use your Totem to found the tribe", 0, 0));
        } else if (p.hasTotem()) {
            out.add(new Goal("Place the Totem near your Nest", 0, 0));
        } else {
            boolean gathered = true;
            if (p.strippedLogs() < LOGS) {
                out.add(new Goal("Gather stripped logs for a Totem", p.strippedLogs(), LOGS));
                gathered = false;
            }
            if (p.boneBlocks() < BONE_BLOCKS) {
                out.add(new Goal("Gather bone blocks for a Totem", p.boneBlocks(), BONE_BLOCKS));
                gathered = false;
            }
            if (p.feathers() < FEATHERS) {
                out.add(new Goal("Gather feathers for a Totem", p.feathers(), FEATHERS));
                gathered = false;
            }
            if (!p.hasCard()) {
                out.add(new Goal("Make a Species Card (paper, ink sac)", 0, 0));
                gathered = false;
            }
            if (gathered) out.add(new Goal("Craft a Totem", 0, 0));
        }
        if (p.dna() < TribeRules.FOUNDING_DNA) out.add(new Goal("Save DNA to found a tribe", p.dna(), TribeRules.FOUNDING_DNA));
        if (p.affordableParts() > 0) out.add(new Goal("Last changes at the Nest: kin hatch with your body", 0, 0));
        return cap(out);
    }


    /**
     * What the tracker needs to know about a chief's tribe.
     *
     * @param cap         its population cap now
     * @param dens        finished Dens
     * @param peak        the most members it has had ({@link dev.primordia.core.tribe.Tribe#peak})
     * @param rivalsWon   rival tribes won so far, of {@code rivalsTotal}
     * @param nextRival   the scouts' word on the nearest rival not yet won ("the Mossback Tribe, about 230 blocks
     *                    north-east"), or empty when every rival that has settled is won
     * @param hutsStarted huts staked or finished so far; none means the tracker asks for the first
     * @param site        the hut being built now, or {@code null}
     */
    public record TribeState(int kin, int population, int food, int upkeepPerDay, boolean starving, boolean freeHatchesLeft,
                             int cap, int dens, int peak, int rivalsWon, int rivalsTotal, String nextRival,
                             int hutsStarted, Site site, RivalStep rival) {
        /** Without the next rival's route: the plain "Win ..." line. */
        public TribeState(int kin, int population, int food, int upkeepPerDay, boolean starving, boolean freeHatchesLeft,
                          int cap, int dens, int peak, int rivalsWon, int rivalsTotal, String nextRival, int hutsStarted, Site site) {
            this(kin, population, food, upkeepPerDay, starving, freeHatchesLeft, cap, dens, peak, rivalsWon, rivalsTotal, nextRival,
                    hutsStarted, site, null);
        }

        /** A new tribe's state: no Dens, no rivals yet. */
        public TribeState(int kin, int population, int food, int upkeepPerDay, boolean starving, boolean freeHatchesLeft) {
            this(kin, population, food, upkeepPerDay, starving, freeHatchesLeft, TribeRules.BASE_POPULATION, 0, population, 0, 0, "");
        }

        /** Without hut news: as if the first hut were already up. */
        public TribeState(int kin, int population, int food, int upkeepPerDay, boolean starving, boolean freeHatchesLeft,
                          int cap, int dens, int peak, int rivalsWon, int rivalsTotal, String nextRival) {
            this(kin, population, food, upkeepPerDay, starving, freeHatchesLeft, cap, dens, peak, rivalsWon, rivalsTotal, nextRival, 1, null);
        }

        public TribeState {
            if (nextRival == null) nextRival = "";
        }
    }

    /**
     * A hut under way: its name, blocks placed of the total, and the block its builder waits for in the stores (an
     * item id like {@code minecraft:oak_planks}, or empty while it isn't stuck).
     */
    public record Site(String hut, int placed, int total, String waitingFor) {
        public Site {
            if (waitingFor == null) waitingFor = "";
        }
    }

    /**
     * The nearest rival not yet won, and how far along the route the chief has started with it (Tribe goals plan, step 1:
     * "say the next concrete step").
     *
     * @param name      "the Mossback Tribe"
     * @param words     the scouts' word on it, as {@link TribeState#nextRival}
     * @param route     the route furthest along ("raid", "trade" or "trials", which is music), or empty before any has started
     * @param have      progress on that route, of {@code need}
     * @param ask       what the rival asks for today ("berries"), for the trade line
     * @param hut       a hut that would help this route and isn't built ("Larder"), or empty
     * @param hutEffect what that hut gives ("unlocks Traders")
     * @param instrument an instrument this rival wants to hear that the chief doesn't carry ("Reed Flute"), or empty
     * @param want       what the chief can do for it next ({@link dev.primordia.core.tribe.RivalWants#words})
     */
    public record RivalStep(String name, String words, String route, int have, int need, String ask, String hut, String hutEffect,
                            String instrument, String want) {
        public RivalStep(String name, String words, String route, int have, int need, String ask, String hut, String hutEffect) {
            this(name, words, route, have, need, ask, hut, hutEffect, "", "");
        }

        /** Whether it is won over by peace and waits for the chief's yes. */
        boolean offers() { return !route.equals("raid") && need > 0 && have >= need; }

        public RivalStep {
            if (instrument == null) instrument = "";
            if (want == null) want = "";
            if (route == null) route = "";
            if (ask == null) ask = "";
            if (hut == null) hut = "";
            if (hutEffect == null) hutEffect = "";
        }
    }

    /**
     * The whole stage in one pinned line above the chores (Tribe playtest, Dec 2026: "did not know his goal"): win the
     * rival tribes, then the members a town needs.
     */
    public static Goal stageGoal(int rivalsWon, int rivalsNeeded, int peak) {
        return stageGoal(rivalsWon, rivalsNeeded, peak, "");
    }

    /**
     * As above, with the tribe's leaning so far ("Welcoming", "Industrious", "Aggressive": the mark it will end the
     * stage with if nothing changes), or empty before the first win (playtest 0.25.8: the Tribe stage showed no
     * leaning the way the Creature stage does).
     */
    public static Goal stageGoal(int rivalsWon, int rivalsNeeded, int peak, String leaning) {
        Goal g = stageGoalPlain(rivalsWon, rivalsNeeded, peak);
        return leaning.isEmpty() ? g : new Goal(g.text() + " · leaning " + leaning, g.have(), g.need());
    }

    private static Goal stageGoalPlain(int rivalsWon, int rivalsNeeded, int peak) {
        int needed = Math.max(1, rivalsNeeded);
        int won = Math.min(rivalsWon, needed), members = Math.min(peak, TribeRules.TOWN_MEMBERS);
        String text = won < needed
                ? "Goal: win " + needed + " rival tribes, by music or by force (" + won + "/" + needed + ")"
                : "Goal: settle " + TribeRules.TOWN_MEMBERS + " members at your camp to found a town (" + members + "/" + TribeRules.TOWN_MEMBERS + ")";
        return new Goal(text, won + members, needed + TribeRules.TOWN_MEMBERS);
    }

    /** What a town brings, said on the pinned line's look-ahead and when the tribe is ready. */
    public static final String TOWN_BRINGS = "A town brings buildings, citizens with jobs, vehicles and rival cities to win.";

    /**
     * The next rival as concrete steps: an instrument it wants that the chief lacks, a hut that helps the route under
     * way, then what the rival wants most and how far it has warmed, or the raid under way.
     */
    static List<Goal> rivalGoals(RivalStep r, int won, int total) {
        List<Goal> out = new ArrayList<>();
        boolean music = r.route().isEmpty() || r.route().equals("trials");
        if (music && !r.instrument().isEmpty()) out.add(new Goal("Craft a " + r.instrument() + ": " + r.name() + " want to hear it", 0, 1));
        if (!r.hut().isEmpty()) out.add(new Goal("Build a " + r.hut() + ": " + lowerFirst(r.hutEffect()), 0, 1));
        out.add(switch (r.route()) {
            case "raid" -> new Goal("Conquer " + r.name() + ": break their Totem, beat their chief", r.have(), r.need());
            case "trade", "trials" -> new Goal(r.offers() ? capital(r.name()) + " offer to join: use their Totem with an empty hand"
                    : "Win over " + r.name() + ": " + (r.want().isEmpty() ? "play for them at their Totem" : r.want()), r.have(), r.need());
            default -> new Goal("Win " + r.words() + ": " + (r.want().isEmpty() ? "play for them at their Totem" : r.want()) + ", or conquer it", won, total);
        });
        return out;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String lowerFirst(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /** "minecraft:oak_planks" as "oak planks". */
    static String itemWords(String id) {
        int colon = id.indexOf(':');
        return (colon >= 0 ? id.substring(colon + 1) : id).replace('_', ' ');
    }

    /**
     * The tribe's goals, most urgent first: food troubles, the first kin, then the way to "Ready to found a town": win
     * the rivals (all settled at founding) and reach 14 members, building Dens for the room. Chores show only when they
     * bite (core gameplay plan, step 2, "fewer nags"): food when kin will go hungry today, and blocks when a builder
     * is stuck waiting for them.
     */
    public static List<Goal> tribeGoals(TribeState t) {
        List<Goal> out = new ArrayList<>();
        if (t.starving()) out.add(new Goal("Feed the Totem: hungry kin will leave", 0, 0));
        if (t.freeHatchesLeft()) out.add(new Goal("Your first kin are hatching", t.kin(), TribeRules.FREE_KIN));
        int today = Math.max(1, t.upkeepPerDay());
        if (!t.starving() && t.food() < today) out.add(new Goal("Lead a hunt: the food runs out today", t.food(), today));
        // The first ten minutes (0.19.0 playtest: "unclear what to do"): plan a hut, then supply its builder when stuck.
        if (t.site() != null) {
            Site s = t.site();
            if (!s.waitingFor().isEmpty())
                out.add(new Goal("Put " + itemWords(s.waitingFor()) + " in the Totem's stores for the " + s.hut(), s.placed(), s.total()));
        } else if (t.hutsStarted() == 0) {
            out.add(new Goal("Plan your first hut: Totem, Huts tab", 0, 1));
        }
        boolean sized = t.peak() >= TribeRules.TOWN_MEMBERS;
        boolean rivalsDone = t.rivalsTotal() > 0 && t.rivalsWon() >= t.rivalsTotal();
        if (sized && rivalsDone) {
            out.add(new Goal("Ready to found a town", 0, 0));
            return cap(out);
        }
        if (!sized && t.population() >= t.cap() && t.cap() < TribeRules.TOWN_MEMBERS && t.dens() < TribeRules.MAX_DENS)
            out.add(new Goal("Build a Den: room for " + TribeRules.POPULATION_PER_DEN + " more", t.dens(), TribeRules.MAX_DENS));
        // The scouts point at the next rival: every rival settles at founding, so there is one from the first minute.
        if (!rivalsDone && t.rival() != null) out.addAll(rivalGoals(t.rival(), t.rivalsWon(), t.rivalsTotal()));
        else if (!rivalsDone && !t.nextRival().isEmpty())
            out.add(new Goal("Win " + t.nextRival(), t.rivalsWon(), t.rivalsTotal()));
        if (!sized)
            out.add(new Goal("Grow the tribe to " + TribeRules.TOWN_MEMBERS, t.population(), TribeRules.TOWN_MEMBERS));
        return cap(out);
    }

    private static List<Goal> cap(List<Goal> out) {
        return out.size() > CreatureGoals.SHOWN ? List.copyOf(out.subList(0, CreatureGoals.SHOWN)) : out;
    }
}
