package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.List;

/**
 * What a rival tribe's chief says when the player greets it (playtest 0.25.8: "chief of a tribe should greet too,
 * albeit with a simpler, cruder greeting"). A city's chief speaks in full sentences ({@code ChiefTalk}); a tribe's
 * chief has a few blunt words: a greeting by mood, then what its tribe listens to and what it wants brought, which
 * is also how a player learns which instruments win this tribe.
 */
public final class RivalChiefTalk {
    private RivalChiefTalk() {}

    private static final String[][] GREET = {
            {"Hah! Friend come. Sit by fire.", "You good. %s glad.", "Friend! Eat with %s."},          // FRIENDLY
            {"Hrm. You. Stand there. No closer.", "Who you? %s watch.", "You walk %s land. Why?"},      // WARY
            {"Grrah! Go! %s bite!", "You bad. Leave, or bleed.", "No talk. %s remember."},              // HOSTILE
    };
    private static final String[] WON = {"Chief! %s walk with you.", "Your fire, our fire.", "%s follow. You lead."};
    private static final String[] MUSIC = {"%s like song. Play %s.", "Make sound! %s. Then %s listen.", "Song good. Bring %s."};
    private static final String[] WANT = {"Bring %s. Much %s.", "%s hungry for %s.", "You carry %s here. Then friends."};

    /**
     * The chief's lines. {@code tribe} is the rival's name ("Nimor Tribe"); {@code instruments} the titles of the
     * instruments it listens to, empty once won; {@code ask} what it wants carried today, or empty; {@code salt}
     * picks among the variants.
     */
    public static List<String> lines(String tribe, RivalRules.Mood mood, boolean won, List<String> instruments, String ask, long salt) {
        String us = shortName(tribe);
        List<String> out = new ArrayList<>();
        if (won) {
            out.add(String.format(pick(WON, salt), us));
            return out;
        }
        out.add(String.format(pick(GREET[mood.ordinal()], salt), us));
        if (mood == RivalRules.Mood.HOSTILE) return out; // no advice from a chief that wants you gone
        if (!instruments.isEmpty()) {
            String list = String.join(", ", instruments);
            int i = (int) Math.floorMod(salt + 1, MUSIC.length);
            out.add(i == 0 ? String.format(MUSIC[0], us, list) : i == 1 ? String.format(MUSIC[1], list, us) : String.format(MUSIC[2], list));
        }
        if (!ask.isEmpty()) {
            int i = (int) Math.floorMod(salt + 2, WANT.length);
            out.add(i == 0 ? String.format(WANT[0], ask, ask) : i == 1 ? String.format(WANT[1], us, ask) : String.format(WANT[2], ask));
        }
        return out;
    }

    /** "Nimor Tribe" → "Nimor": how the chief names its own people. */
    static String shortName(String tribe) {
        return tribe.endsWith(" Tribe") ? tribe.substring(0, tribe.length() - " Tribe".length()) : tribe;
    }

    private static String pick(String[] from, long salt) {
        return from[(int) Math.floorMod(salt, from.length)];
    }
}
