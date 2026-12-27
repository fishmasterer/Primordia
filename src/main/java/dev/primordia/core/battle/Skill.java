package dev.primordia.core.battle;

/** How well a soldier fights: one number from 0 to 1 that goes by its tier, and what follows from that. {@link SkillTuning} has the figures. */
public final class Skill {
    private Skill() {}

    static double level(int tier) {
        SkillTuning t = SkillTuning.now();
        return switch (Math.max(1, Math.min(6, tier))) {
            case 1 -> t.level1();
            case 2 -> t.level2();
            case 3 -> t.level3();
            case 4 -> t.level4();
            case 5 -> t.level5();
            default -> t.level6();
        };
    }

    /** The chance that it does something about a blow it could see coming. */
    static double sees(Fighter f) {
        SkillTuning t = SkillTuning.now();
        return Math.min(1, t.guards() + t.guardsMore() * Math.sqrt(level(f.tier)));
    }

    /** The chance that what it does is right: for certain for those who read the blow, and for the rest often enough. */
    static double answers(Fighter f) {
        SkillTuning t = SkillTuning.now();
        double l = level(f.tier), reads = l * l * l;
        return reads + (1 - reads) * Math.min(1, t.right() + t.rightMore() * l);
    }

    /** The chance that it sees its own blow will be guarded, and makes another. */
    static double changes(Fighter f) {
        return Math.max(0, Math.pow(level(f.tier), 2.5) - SkillTuning.now().changesLess());
    }

    /** How often one with a shield has it up when a shot comes, out of a wall of shields. */
    static double shields(Fighter f) {
        SkillTuning t = SkillTuning.now();
        return Math.min(1, t.shields() + t.shieldsMore() * level(f.tier) + (f.group != null && f.group.stance == Group.Stance.HOLD ? t.shieldsHeld() : 0));
    }

    /** How long a shooter takes between two shots, beside one in the middle: tier III. */
    public static double takes(int tier) {
        double least = SkillTuning.now().shoots();
        return (least + (1 - least) * level(3)) / (least + (1 - least) * level(tier));
    }

    /** How far its shots go astray, beside one in the middle: tier III. */
    public static double strays(int tier) {
        return (1 - level(tier)) / Math.max(0.01, 1 - level(3));
    }
}
