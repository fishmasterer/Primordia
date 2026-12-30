package dev.primordia.core.tribe;

import dev.primordia.core.tribe.RivalPersonality.Trait;

import java.util.ArrayList;
import java.util.List;

/**
 * What a rival tribe's chief says (playtest 0.25.8: "chief of a tribe should greet too, albeit with a simpler, cruder
 * greeting"; 25 Dec 2026: "expand on the dialogue between player and tribes, especially the chief"). A city's chief
 * speaks in full sentences ({@code ChiefTalk}); a tribe's chief has a few blunt words, in the voice of its tribe's
 * fixed trait: a Cautious chief is careful, a Proud one boasts, a Curious one asks, an Austere one barely talks. It
 * greets by mood and remembers the last thing the player's tribe did to it; asked, it tells who its tribe is (and its
 * hidden trait once the player has learnt it), what it wants, and answers a gift, a song or a demand.
 */
public final class RivalChiefTalk {
    private RivalChiefTalk() {}

    /** What the player's tribe last did to this rival, which its chief brings up in a greeting. */
    public enum Deed { GIFT, LOAD, SONG_GOOD, SONG_BAD, THEFT, GUARD_FELL, RAIDERS_FELL, DEMAND_PAID, DEMAND_REFUSED, BLOSSOMS;
        /** Whether it hurt the rival. */
        public boolean harm() {
            return this == THEFT || this == GUARD_FELL || this == RAIDERS_FELL || this == DEMAND_PAID || this == DEMAND_REFUSED;
        }
    }

    /** How the chief answers something done on its talk screen. */
    public enum Reply { GIFT_TAKEN, GIFT_CAPPED, GIFT_FULL, NOT_FOOD, DEMAND_YIELD, DEMAND_REFUSED, DEMAND_NOT_TODAY, SONG_START, BYE }

    /** Days a chief keeps a deed in mind. */
    public static final int MEMORY_DAYS = 3;

    // Rows follow the fixed traits a tribe can have: Cautious, Proud, Curious, Austere (see RivalPersonality). %1$s is its people's name.
    private static final String[][][] GREET = {
            { // CAUTIOUS
                    {"Friend. You come slow, good. %1$s glad.", "Ah, you. Sit. No danger here.", "Friend near. %1$s sleep easy."},
                    {"Stop. Hands where %1$s see.", "Slow. Slow. Why you here?", "You walk quiet? Good. Stay there."},
                    {"Go! %1$s hide young from you!", "No closer! We call all hunters!", "You bring bad. Leave %1$s land."}},
            { // PROUD
                    {"Hah! Strong friend come. Sit by fire.", "You good hunter. %1$s say so.", "Friend! Eat meat with %1$s."},
                    {"You stand before %1$s chief. Lower head.", "Small one. What you want from strong %1$s?", "Hrm. You smell of other hunt. Speak."},
                    {"Grrah! Go, or %1$s bite!", "You weak. Leave, or bleed.", "%1$s chief eat you. Go!"}},
            { // CURIOUS
                    {"Friend! What you bring? Show %1$s!", "You again! Good. Tell new thing.", "Friend come! %1$s want hear story."},
                    {"Strange body. Where you from? Speak.", "Hm. You look different. %1$s watch you.", "Who you? Why you walk %1$s land?"},
                    {"No more look. Go away!", "You bad thing. %1$s not want know you.", "Leave! %1$s remember your face."}},
            { // AUSTERE
                    {"Friend. Sit.", "You. Good. %1$s remember.", "Fire warm. Stay little."},
                    {"Speak. Then go.", "What.", "%1$s have nothing for you."},
                    {"Go.", "No talk. %1$s remember.", "Leave, or fall."}},
    };
    private static final String[] WON = {"Chief! %1$s walk with you.", "Your fire, our fire.", "%1$s follow. You lead."};
    private static final String[] MUSIC = {"%1$s like song. Play %2$s.", "Make sound! %2$s. Then %1$s listen.", "Song good. Bring %2$s."};
    private static final String[] WANT = {"Bring %2$s. Much %2$s.", "%1$s hungry for %2$s.", "You carry %2$s here. Then friends."};

    private static final String[][] REMEMBER = {
            {"Your food still in our bellies. Good.", "You feed %1$s. %1$s not forget."},                       // GIFT
            {"You carry much. %1$s see.", "Load good. Strong back."},                                          // LOAD
            {"Your song still in my ears. Good song.", "%1$s sing your song by fire."},                        // SONG_GOOD
            {"Your song bad. Ears hurt. Try again.", "Song break in middle. Hmph."},                           // SONG_BAD
            {"Our food gone. Your smell on store.", "Thief. %1$s know it was you."},                           // THEFT
            {"You break my hunters. Hmm. Strong.", "My guard sleep forever. Because you."},                    // GUARD_FELL
            {"Our raiders not come home. You did this.", "You beat our raid. %1$s angry. Little proud too."},  // RAIDERS_FELL
            {"We give you food. You happy now?", "%1$s pay. %1$s not like pay."},                              // DEMAND_PAID
            {"You ask food with stick. We laugh.", "Your staff not scare %1$s."},                              // DEMAND_REFUSED
            {"Sky flowers! %1$s still talk of them.", "You make sky bloom. Good magic."},                      // BLOSSOMS
    };

    private static final String[][] WHO = {
            {"We %1$s. We eat leaf and root. We watch, we hide, we live.", "%1$s graze. %1$s never first to fight."},  // CAUTIOUS
            {"We %1$s. We hunt. Every %1$s born with teeth.", "%1$s strong. Others run from %1$s."},                   // PROUD
            {"We %1$s. We eat all things. We see all things.", "%1$s ask, %1$s learn, %1$s taste."},                  // CURIOUS
            {"%1$s. We need little.", "We %1$s. Less talk, more living."},                                              // AUSTERE
    };

    /**
     * The chief's greeting lines. {@code tribe} is the rival's name ("Nimor Tribe"); {@code instruments} the titles of
     * the instruments it listens to, empty once won; {@code ask} what it wants carried today, or empty; {@code salt}
     * picks among the variants. Kept for the plain card a client without the talk screen sees.
     */
    public static List<String> lines(String tribe, RivalRules.Mood mood, boolean won, List<String> instruments, String ask, long salt) {
        return lines(tribe, Trait.AUSTERE, mood, won, instruments, ask, salt);
    }

    /** As above, in the voice of the tribe's fixed {@code trait}. */
    public static List<String> lines(String tribe, Trait trait, RivalRules.Mood mood, boolean won, List<String> instruments, String ask, long salt) {
        List<String> out = new ArrayList<>();
        out.add(greet(tribe, trait, mood, won, salt));
        if (won || mood == RivalRules.Mood.HOSTILE) return out; // no advice from a chief that wants you gone
        out.addAll(wants(tribe, instruments, ask, salt));
        return out;
    }

    /** The first thing the chief says: by mood, in its trait's voice; a won chief follows you. */
    public static String greet(String tribe, Trait trait, RivalRules.Mood mood, boolean won, long salt) {
        String us = shortName(tribe);
        if (won) return String.format(pick(WON, salt), us);
        return String.format(pick(GREET[voice(trait)][mood.ordinal()], salt), us);
    }

    /**
     * What the chief remembers of {@code deed}, coloured by its whole personality: a Forgiving chief lets harm go, a
     * Warlike one respects a fight, a Greedy one wants more, a Stubborn one isn't won by one kindness.
     */
    public static String remember(String tribe, RivalPersonality who, Deed deed, long salt) {
        String us = shortName(tribe);
        if (deed.harm() && who.has(Trait.FORGIVING)) return String.format("You hurt us. %1$s remember... but fire still warm.", us);
        if (deed == Deed.GUARD_FELL && who.has(Trait.WARLIKE)) return "You fight good! Hah! Again some day.";
        if (deed == Deed.GIFT && who.has(Trait.GREEDY)) return "Food good. More food better.";
        if (!deed.harm() && who.has(Trait.STUBBORN) && Math.floorMod(salt, 2) == 0) return String.format("Good. Not enough. %1$s need more.", us);
        return String.format(pick(REMEMBER[deed.ordinal()], salt), us);
    }

    /**
     * "Who are you?": who its people are in its fixed trait's words, how many, and its hidden trait only once the
     * player has dealt with it enough to learn it ({@link RivalTribe#hiddenKnown()}).
     */
    public static List<String> who(String tribe, RivalPersonality who, boolean hiddenKnown, int members, long salt) {
        String us = shortName(tribe);
        List<String> out = new ArrayList<>();
        out.add(String.format(pick(WHO[voice(who.fixed())], salt), us));
        out.add(members <= 1 ? "Only chief left. Chief enough." : "We " + members + " strong.");
        if (!hiddenKnown) out.add("More you not know. Deal with " + us + " more, then see.");
        else out.add(String.format(switch (who.hidden()) {
            case WARLIKE -> "Fight make %1$s strong. We like fight.";
            case GREEDY -> "Bring much, get much friend. %1$s count everything.";
            case FORGIVING -> "Bad day come, bad day go. %1$s not hold grudge.";
            case STUBBORN -> "%1$s not change mind fast. Win us slow.";
            default -> "%1$s are %1$s. That all.";
        }, us));
        return out;
    }

    /** "What you want?": the instruments it listens to and what it wants carried today. */
    public static List<String> wants(String tribe, List<String> instruments, String ask, long salt) {
        String us = shortName(tribe);
        List<String> out = new ArrayList<>();
        if (!instruments.isEmpty()) out.add(String.format(MUSIC[(int) Math.floorMod(salt + 1, MUSIC.length)], us, String.join(", ", instruments)));
        if (!ask.isEmpty()) out.add(String.format(WANT[(int) Math.floorMod(salt + 2, WANT.length)], us, ask));
        return out;
    }

    /** The chief's answer to something done on its screen, in its trait's voice where it has one. */
    public static String reply(String tribe, Trait trait, Reply reply, RivalRules.Mood mood) {
        String us = shortName(tribe);
        int v = voice(trait);
        String line = switch (reply) {
            case GIFT_TAKEN -> new String[]{"Food. Thank. %1$s trust little more.", "Hm. Good meat? %1$s take.", "Ooh! What this? Taste good!", "Good."}[v];
            case GIFT_CAPPED -> "Food good. But gift alone not make friend. Do more.";
            case GIFT_FULL -> "Enough gift. Belly full. Now song!";
            case NOT_FOOD -> "That not food. Bring food.";
            case DEMAND_YIELD -> new String[]{"Take! Take, and go!", "Grr. Take food. This time.", "You strong now? Hm. Take.", "Take. Go."}[v];
            case DEMAND_REFUSED -> new String[]{"No! We call hunters!", "Hah! You small. %1$s give nothing!", "Why give? You not strong. No.", "No."}[v];
            case DEMAND_NOT_TODAY -> "You ask already. Not again today.";
            case SONG_START -> "Play! %1$s listen.";
            case BYE -> mood == RivalRules.Mood.HOSTILE ? "Go. Not come back."
                    : new String[]{"Go slow. Go safe.", "Go. Hunt well.", "Come back! Bring story!", "Go."}[v];
        };
        return String.format(line, us);
    }

    /** What the chief says about the trade pact ({@link PactRules}): naming its price, and answering an offer or a payment. */
    public enum Pact { PRICE, AGREED, COUNTER, ENDS_TALK, SHORT, SEALED }

    // Rows follow Pact, then the voices. %1$s is its people's name, %2$s the price ("3 loads of fish").
    private static final String[][] PACT = {
            {"You carry far, not cheat. Pact, maybe. %2$s.", "%1$s chief make pact with strong only. Price: %2$s!",
                    "Pact! New thing! You bring %2$s, yes?", "Pact. %2$s."},                                        // PRICE
            {"Hm. Hm. Safe enough. %2$s, then pact.", "Hah! You bargain like hunter. %2$s. Bring!",
                    "Ooh, clever! Yes, %2$s. Go get!", "Fair. %2$s."},                                              // AGREED
            {"Too little. Winter long. %2$s.", "You insult %1$s! %2$s!",
                    "Hm, no. Why so small? Try %2$s.", "No. %2$s."},                                                // COUNTER
            {"Too much talk. %1$s nervous now. Come tomorrow.", "Enough! Chief not trader. Come tomorrow!",
                    "Head full of numbers. Tomorrow we play again.", "Done talking. Tomorrow."},                    // ENDS_TALK
            {"Not all here. %1$s wait. %2$s.", "Where rest? %1$s want %2$s!",
                    "I count. Not enough! %2$s.", "Not enough. %2$s."},                                             // SHORT
            {"Good. %1$s not hide from you now. We walk with you.", "Pact! Strong with strong. %1$s hunt beside you!",
                    "Pact made! Now show %1$s everything!", "Done. We follow."},                                    // SEALED
    };

    /**
     * The chief on the pact, in its fixed trait's voice. {@code loads} of {@code goods} is the price it now asks, or
     * the agreed one. Turning an offer down it adds a word from its hidden trait, which a full route has always taught
     * the player ({@link RivalTribe#hiddenKnown()}).
     */
    public static String pact(String tribe, RivalPersonality who, Pact about, int loads, String goods) {
        String us = shortName(tribe);
        String line = PACT[about.ordinal()][voice(who.fixed())];
        if (about == Pact.COUNTER) line += switch (who.hidden()) {
            case WARLIKE -> " Or we fight for it. Fight fun too.";
            case GREEDY -> " %1$s count every one.";
            case FORGIVING -> " No anger. Ask again.";
            case STUBBORN -> " %1$s not bend easy.";
            default -> "";
        };
        return String.format(line, us, loads(loads) + " of " + goods);
    }

    /** "1 load" or "3 loads". */
    public static String loads(int n) {
        return n == 1 ? "1 load" : n + " loads";
    }

    private static final String[][] MEMBER = {
            {"Chief like you. I like you, little.", "You friend? Then pass.", "Hah. You again."},          // FRIENDLY
            {"Chief say watch you. I watch.", "Not your food. Go.", "Talk to chief. Not me."},           // WARY
            {"Grr. Go!", "You come closer, I bite.", "Chief say you bad."},                              // HOSTILE
    };
    private static final String[] MEMBER_WON = {"Chief say you lead now. I follow.", "Your fire, my fire.", "Hunt with you? Good."};

    /** What one of the rival's members (not its chief) says when greeted. */
    public static String member(RivalRules.Mood mood, boolean won, long salt) {
        return won ? pick(MEMBER_WON, salt) : pick(MEMBER[mood.ordinal()], salt);
    }

    /** Which voice a trait speaks in: a hidden trait never sets the voice, so any other falls back to Austere. */
    static int voice(Trait t) {
        return switch (t) {
            case CAUTIOUS -> 0;
            case PROUD -> 1;
            case CURIOUS -> 2;
            default -> 3;
        };
    }

    /** "Nimor Tribe" → "Nimor": how the chief names its own people. */
    static String shortName(String tribe) {
        return tribe.endsWith(" Tribe") ? tribe.substring(0, tribe.length() - " Tribe".length()) : tribe;
    }

    private static String pick(String[] from, long salt) {
        return from[(int) Math.floorMod(salt, from.length)];
    }
}
