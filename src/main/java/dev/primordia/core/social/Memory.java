package dev.primordia.core.social;

/**
 * What one wild creature remembers of one player, from -100 to +100, on top of the player's standing with its whole
 * species. Feed it, let it sniff you or leave food for it and this one animal comes to trust you; hit it, or let it
 * see you hurt its herd, and it fears you, whatever the rest of its kind think.
 */
public final class Memory {
    private Memory() {}

    public static final int MIN = -100, MAX = 100;
    /** Good turns: fed by hand, ate food you left for it, sniffed you over, was petted. */
    public static final int FED = 15, OFFERING = 10, SNIFFED = 8, PETTED = 5;
    /** Bad turns: you hit it, it saw you hit or kill one of its herd, you hurt its herd's young. */
    public static final int HIT = -30, SAW_HIT = -10, SAW_KILL = -25, HURT_YOUNG = -40;
    /** How far a herd member sees what you do to another. */
    public static final double WITNESS_RANGE = 12;
    /** From these marks on it trusts or fears you. */
    public static final int TRUSTS = 30, FEARS = -30;
    /** It can be petted again after this long. */
    public static final int PET_GAP_TICKS = 30 * 20;

    public enum Feeling { FEARS, INDIFFERENT, TRUSTS }

    public static Feeling feeling(int memory) {
        return memory >= TRUSTS ? Feeling.TRUSTS : memory <= FEARS ? Feeling.FEARS : Feeling.INDIFFERENT;
    }

    public static int change(int memory, int delta) {
        return Math.max(MIN, Math.min(MAX, memory + delta));
    }

    /**
     * How this one creature treats you: its species' band, one band better if it trusts you and one worse if it
     * fears you. Trust never makes an animal Allied on its own (that is the species' to give).
     */
    public static Reputation.Band seenAs(Reputation.Band species, int memory) {
        Reputation.Band[] all = Reputation.Band.values();
        return switch (feeling(memory)) {
            case TRUSTS -> species.ordinal() >= Reputation.Band.FRIENDLY.ordinal() ? species : all[species.ordinal() + 1];
            case FEARS -> species == Reputation.Band.HOSTILE ? species : all[species.ordinal() - 1];
            case INDIFFERENT -> species;
        };
    }

    /** It lets you touch it if it trusts you, or if its kind is Friendly or better and it doesn't fear you. */
    public static boolean letsYouPet(Reputation.Band species, int memory) {
        Feeling f = feeling(memory);
        return f == Feeling.TRUSTS || (f != Feeling.FEARS && species.ordinal() >= Reputation.Band.FRIENDLY.ordinal());
    }
}
