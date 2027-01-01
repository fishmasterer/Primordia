package dev.primordia.core.skill;

/** What each point of a skill gives, and what learning takes (docs/skills.md). Pure. Bannerlord's numbers, but for those said to be ours, and none is playtested. */
public final class SkillRules {
    private SkillRules() {}

    // ---- what a point gives -----------------------------------------------------------------------------------------

    /**
     * What a way of fighting adds to the damage of its blows. Where techniques have taken the place of talents (Claws and jaws, Tail and horns)
     * points add nothing: every body has {@link #PRACTISED}, whatever it knows. Shooting still adds a share a point until it follows.
     */
    public static double damage(Skill fighting, double value) {
        return switch (fighting) {
            case CLAWS, TAIL, SHOOTING -> PRACTISED;
            default -> 0;
        };
    }

    /**
     * What points used to add at 60, which the fights with the apexes were set for ({@code FightModel.grown}): it is part of every blow now. With
     * more the apexes fall too fast alone, and their fights are the most closely set there are. Ours.
     */
    public static final double PRACTISED = 0.09;

    /** The most that all of it adds against another player or anything of theirs, in peace and in a declared war. Ours. */
    public static final double MOST_AT_PLAYERS = 0.20, MOST_AT_WAR = 0.40;

    /**
     * How much faster plain blows come. It stays small: Minecraft lets a hit through only twice a second, so blows much faster than that are
     * lost more often than they land. What points of Claws and jaws shorten is the wait of a Lunge and of its Heavy moves ({@link #rest}).
     */
    public static double blows(double claws) { return 0.0007 * claws; }

    /** How long a Heavy move of tail and horns winds up, as a share of what it did. */
    public static double heavy(double tail) { return 1 / (1 + 0.0006 * tail); }

    /**
     * How long such a move rests before the next, as a share of what it did. Ours: points make the move come oftener where they made it hit
     * harder, by so much that at no level it does less in a fight than it did with 0.16% more damage and 0.06% less rest a point
     * ({@code TechniqueTests}). At 300 the rest is three fifths of what it was.
     */
    public static double rest(double points) { return 1 / (1 + 0.0021 * points); }

    /**
     * How long a shot takes to wind up and the part waits before the next, as a share of what it did. Ours: 0.08% a point, so that at no level
     * a shooter does less over a fight than with the 0.11% damage a point there was ({@code TechniqueTests}). How hot the part gets is as it was.
     */
    public static double reload(double shooting) { return 1 / (1 + 0.0008 * shooting); }

    /** How far shots stray, as a share of what they did. */
    public static double spread(double shooting) { return 1 - 0.0009 * shooting; }

    /** How much faster somebody walks and runs: half of Bannerlord's, to stay under Minecraft's Speed I. */
    public static double pace(double running) { return 0.0005 * running; }

    /** How much of a push they stand up to. Ours. */
    public static double footing(double running) { return 0.0005 * running; }

    /** What the Evade key costs, as a share of what it did: 0.1% less a point. Ours. */
    public static double evade(double evading) { return 1 - 0.001 * evading; }

    /** How much more standing a deed that pleases wins. */
    public static double standing(double befriending) { return 0.005 * befriending; }

    /** How much more is found after a fight. */
    public static double loot(double looting) { return 0.0025 * looting; }

    /** How much better a party does in a fight nobody sees. */
    public static double unseen(double tactics) { return 0.001 * tactics; }

    /** How much harder a party's troops hit on a battlefield. Ours: Bannerlord gives this by talents alone. */
    public static double blow(double tactics) { return 0.0003 * tactics; }

    /** How much faster a town's builders work, a siege camp makes engines, and a player digs: the last is ours, and stays under Haste I. */
    public static double town(double building) { return 0.0025 * building; }
    public static double engines(double building) { return 0.001 * building; }
    public static double mining(double building) { return 0.0003 * building; }

    /** How much further a party's food goes. Ours. */
    public static double food(double providing) { return 0.001 * providing; }

    // ---- learning ---------------------------------------------------------------------------------------------------

    /** The experience one more point takes: 30 for the first, and each after it 10 and its number more than the last. */
    static double cost(int point) {
        return 30 + (point - 1) * 10.0 + (point - 1) * (double) point / 2;
    }

    private static final double[] AT = new double[Skill.TOP + 1];
    static {
        for (int i = 1; i <= Skill.TOP; i++) AT[i] = AT[i - 1] + cost(i);
    }

    /** The experience it takes in all to come this far. */
    public static double experience(double value) {
        int at = (int) Math.max(0, Math.min(Skill.TOP, value));
        return at == Skill.TOP ? AT[at] : AT[at] + (value - at) * (AT[at + 1] - AT[at]);
    }

    /** What each raw experience was worth before attributes and focus said so for each skill. */
    static final double BEFORE = Growth.PACE * (1 + 0.4 * 3 + 2);

    /** The most a day teaches of a skill, in raw experience, and the most of that which Minecraft's own ways fill. Ours. */
    public static final int DAY = 3_000, DAY_MINECRAFT = DAY / 2;

    /** How much of what was done still teaches: {@code all} and {@code minecraft} are what today did already. */
    public static int learns(int experience, int all, int minecraft, boolean isMinecraft) {
        int room = isMinecraft ? Math.min(DAY - all, DAY_MINECRAFT - minecraft) : DAY - all;
        return Math.max(0, Math.min(experience, room));
    }

    /** A sheet after something taught it, as far as the day lets it. */
    public static Sheet learnt(Sheet was, Skill s, int experience, boolean minecraft, long day) {
        return learnt(was, s, experience, minecraft, day, 1);
    }

    /** The same in a world where everything done counts {@code speed} times. What a day teaches is still counted as it was done. */
    public static Sheet learnt(Sheet was, Skill s, int experience, boolean minecraft, long day, double speed) {
        int n = learns(experience, was.today().of(s, day), was.today().minecraft(s, day), minecraft);
        if (n == 0) return was;
        Sheet from = was.begun();
        Growth g = from.growth();
        return from.learnt(s, after(g, s, from.value(s), n * speed), n, minecraft ? n : 0, day).with(g.withRaw(g.raw() + n * speed));
    }

    /** How far so much raw experience brings a skill: slower with each point past what attribute and focus are good for, until it stops. */
    public static double after(Growth g, Skill s, double value, double raw) {
        while (value < Skill.TOP) {
            int at = Sheet.level(value);
            double rate = g.rate(s, at), left = (at + 1 - Math.max(value, at)) * cost(at + 1);
            if (raw * rate < left) return Math.max(value, at) + raw * rate / cost(at + 1);
            raw -= left / rate;
            value = at + 1;
        }
        return Skill.TOP;
    }

    // ---- what teaches -----------------------------------------------------------------------------------------------

    /** A blow or a shot that took so much health, from {@code far} blocks off. */
    public static double blow(double damage, double far) { return 4 * Math.max(0, damage) * (1 + Math.min(far, 64) / 64); }

    /** So many blocks run, swum, climbed or glided: more with something after them. */
    public static double ran(double blocks, boolean chased) { return blocks * (chased ? 2 : 0.5); }

    /** One blow that a sidestep, a brace or a parry met. */
    public static final int SIDESTEPPED = 40, BRACED = 25, PARRIED = 60;

    /** A fight that a party of theirs won, and one that it didn't. */
    public static final int WON = 1_000, FOUGHT = 500;
    /** One who was hired, and one troop made better. */
    public static final int RECRUITED = 40, UPGRADED = 40;
    /** Each credit found after a fight, before the world's money scale, each captive taken or sold, and a structure's chest that nobody had opened. */
    public static final int LOOT_MONEY = 1, CAPTIVE = 40, CHEST = 150;
    /** Each point of standing won. */
    public static final int STANDING = 40;
    /** An animal tamed, and a villager cured. */
    public static final int TAMED = 200, CURED = 750;
    /** A villager's or wandering trader's deal: twenty fill what Minecraft teaches in a day. */
    public static final int VILLAGER = DAY_MINECRAFT / 20;
    /** A building finished, an engine or ladders made at a siege, and a city's wall broken. */
    public static final int BUILT = 750, ENGINE = 500, BREACHED = 1_000;
    /** An ore that gives experience in Minecraft, plain stone, and a block placed on their own land. */
    public static final int ORE = 20, STONE = 1, PLACED = 2;
    /** An evening on which nobody of theirs went hungry, and for each who ate. */
    public static final int FED = 250, FED_EACH = 25;
    public static double fed(int mouths) { return FED + FED_EACH * (double) mouths; }

    /** A ripe plant harvested, two animals bred, and each thing cooked. */
    public static final int HARVESTED = 8, BRED = 60, COOKED = 8;
    /** One who recovered from a knock-out, a hurt pet fed, and a stand of healing potions, with the ticks that takes. */
    public static final int RECOVERED = 250, PET = 25, POTIONS = 150, BREWING = 400;
    /** Each piece of a mineral out of a furnace. */
    public static final int SMELTED = 30;
}
