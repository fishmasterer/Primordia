package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a rival city's chief says when a player uses it (0.24.6 playtest: "do the chiefs not talk?"). A greeting that
 * shows where your town stands with the city, a word on what this city values (its trait, so the player learns which
 * of the three ways wins it), what it is short of, and once it is yours, how it is held. Plain words, a few lines.
 */
public final class ChiefTalk {
    private ChiefTalk() {}

    /** Relation tiers: at or below {@link #HOSTILE} the chief is hostile, from {@link #WARM} warm, from {@link #CLOSE} close. */
    public static final int HOSTILE = -50, WARM = 40, CLOSE = 75;

    public enum Mood { HOSTILE, COLD, NEUTRAL, WARM, CLOSE }

    public static Mood mood(RivalTrait trait, int relation, boolean attacked) {
        if (attacked || relation <= HOSTILE) return Mood.HOSTILE;
        if (relation <= trait.routeOpensAt()) return Mood.COLD;
        if (relation >= CLOSE) return Mood.CLOSE;
        if (relation >= WARM) return Mood.WARM;
        return Mood.NEUTRAL;
    }

    /**
     * The chief's lines. {@code town} is the speaker's town, or null for a player with none; {@code want} an item
     * name the city is short of, or null.
     */
    public static List<String> lines(String city, RivalTrait trait, String town, Optional<HeldKind> held, int relation,
                                     boolean attacked, String want) {
        List<String> out = new ArrayList<>();
        if (town == null) {
            out.add("Welcome to " + city + ", traveller. When you speak for a town of your own, come and speak with me.");
            out.add(advice(trait));
            return out;
        }
        if (held.isPresent()) {
            out.add(heldLine(city, town, held.get()));
            if (want != null) out.add("We're short of " + want + " this season, if " + town + " can spare it.");
            return out;
        }
        out.add(switch (mood(trait, relation, attacked)) {
            case HOSTILE -> "You have a nerve, walking into " + city + " after what " + town + " has done.";
            case COLD -> city + " has no quarrel with " + town + ". No friendship either.";
            case NEUTRAL -> city + " knows the name of " + town + ". Let's see what it comes to mean here.";
            case WARM -> city + " remembers its friends, and " + town + " is one. You're welcome at my hall.";
            case CLOSE -> "Between " + city + " and " + town + " there's little left to settle. Soon we may stand as one.";
        });
        out.add(advice(trait));
        if (want != null) out.add("We're short of " + want + " this season.");
        return out;
    }

    /** What this city values, in its chief's words: the way to win it. */
    public static String advice(RivalTrait trait) {
        return switch (trait) {
            case MARTIAL -> "Strength is the only coin I count. Prove yours at our Games, or at our gates.";
            case MERCHANT -> "Open a road to our market and we'll both grow rich. Our keeper by the stall sets the terms.";
            case DEVOUT -> "Come and sing with us at the temple. Trade means little to my people.";
            case BUILDER -> "Bring stone and timber by the cartload, and see what we raise with it.";
            case HERMIT -> "We keep to ourselves. Share a Feast with us, if you must share anything.";
        };
    }

    static String heldLine(String city, String town, HeldKind kind) {
        return switch (kind) {
            case OCCUPIED -> city + " flies " + town + "'s banner because it must. We keep the peace, as you ordered.";
            case PARTNER -> "Trade made us partners, and partners we stay. " + city + " prospers with " + town + ".";
            case KINDRED -> city + " chose " + town + " as kin. My people are glad of it.";
            case CHARTERED -> city + " stands by its charter from " + town + ". What would you have of us?";
            default -> city + " stands with " + town + " now. What would you have of us?";
        };
    }
}
