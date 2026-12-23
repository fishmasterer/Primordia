package dev.primordia.core.voyage.mind;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireRules;

/**
 * What an empire's turn does toward a players' town, once its score picked an act at one of the town's stars
 * (Spore's turn toward the player). The town must not be shielded ({@link EmpireMind.View#open}); after that:
 * <ul>
 *   <li>not met yet: a welcome (the alliance-minded act) or a warning (the war-minded one), once;</li>
 *   <li>the alliance act calls with an alliance offer when the alliance curve on its opinion is over one half, and
 *       with a plain friendly call otherwise;</li>
 *   <li>the war act demands tribute once while its opinion is above its war line, and declares war at or under it,
 *       but only after it warned or demanded on an earlier day ({@code TalkRules.declaresNow});</li>
 *   <li>a raid only once at war, at a colony, and never while the town is offline.</li>
 * </ul>
 * Pure.
 */
public final class TowardTown {
    private TowardTown() {}

    public enum Step { NOTHING, WELCOME, WARNING, OFFER, FRIENDLY, DEMAND, DECLARE, RAID }

    /**
     * @param met            whether the town has met the empire
     * @param firstDone      whether the empire has made its first act toward the town already
     * @param stance         their stance
     * @param meter          the town's standing with the empire, its opinion of the town
     * @param demanded       whether it has demanded tribute of the town already
     * @param warnedDaysAgo  days since it first warned or demanded, or negative if it has done neither
     */
    public static Step step(Empire e, EmpireMind.Act act, boolean met, boolean firstDone, Stance stance, int meter, boolean demanded, long warnedDaysAgo) {
        if (e.core()) return Step.NOTHING; // the Gloam keep their fixed ways
        if (!met) {
            if (firstDone) return Step.NOTHING; // shielded until met
            return switch (act) {
                case ALLY -> Step.WELCOME;
                case WAR -> Step.WARNING;
                default -> Step.NOTHING;
            };
        }
        return switch (act) {
            case ALLY -> stance != Stance.NEUTRAL ? Step.NOTHING : EmpireMind.allianceCurve(meter) > 0.5 ? Step.OFFER : Step.FRIENDLY;
            case WAR -> {
                if (stance != Stance.NEUTRAL) yield Step.NOTHING;
                if (!EmpireRules.declares(e, stance, meter)) yield demanded ? Step.NOTHING : Step.DEMAND;
                if (warnedDaysAgo >= 1) yield Step.DECLARE;
                yield warnedDaysAgo < 0 ? Step.WARNING : Step.NOTHING;
            }
            case RAID -> stance == Stance.WAR ? Step.RAID : Step.NOTHING;
            default -> Step.NOTHING;
        };
    }
}
