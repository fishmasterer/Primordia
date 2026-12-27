package dev.primordia.core.fx;

import java.util.List;
import java.util.Map;
import java.util.function.DoubleFunction;

/** What is seen round an apex as it dies, timed to {@link dev.primordia.core.anim.DeathMotion}. All of it is a picture: none of it touches anybody. */
public final class DeathFx {
    private DeathFx() {}

    /**
     * @param from  the tick of its death this begins
     * @param until the tick it is gone again, for one that lasts
     * @param ahead with side (to its right) and up: where, blocks from the middle of its feet
     * @param rises blocks a tick
     */
    public record Cue(int from, int until, ApexFx what, Dye dye, double ahead, double side, double up, double rises, float... v) {
        /** The tick it is over. */
        public double ends() { return what.lasts ? until : from + what.ticks(v); }
    }

    /** By body, for one so many blocks from its middle to its side. */
    private static final Map<String, DoubleFunction<List<Cue>>> OWN = Map.of("mire", r -> List.of(
            new Cue(3, 0, ApexFx.BURST, Dye.MUD, r * 0.7, 0, 0, 0, 1.2f),
            // The croak that breaks: twice, and the second hardly comes out of it.
            new Cue(26, 47, ApexFx.FROTH, Dye.MUD, r + 0.4, 0, 0.3, 0, 0.8f),
            new Cue(48, 0, ApexFx.CROAK, Dye.MUD, 0, 0, 0, 0, (float) r, (float) r + 3.2f),
            new Cue(55, 0, ApexFx.CROAK, Dye.MUD, 0, 0, 0, 0, (float) r, (float) r + 1.3f),
            // Over it goes, and the mud with it.
            new Cue(71, 0, ApexFx.SPLASH, Dye.MUD, 0, r * 0.6, 0, 0, (float) r * 1.25f, (float) r * 2.4f),
            // What was left in it comes out, one after the other, and the last of them goes up on its own.
            new Cue(76, 85, ApexFx.BUBBLE, Dye.MUD, r * 1.2, r * 0.4, 0.7, 0.03),
            new Cue(85, 0, ApexFx.POP, Dye.MUD, r * 1.2, r * 0.4, 0.97, 0, 0),
            new Cue(80, 97, ApexFx.BUBBLE, Dye.MUD, r * 1.35, -r * 0.1, 0.7, 0.075),
            new Cue(97, 0, ApexFx.POP, Dye.MUD, r * 1.35, -r * 0.1, 1.98, 0, 0)));

    /** Those of the apex with this sculpted body, or none. */
    public static List<Cue> of(String body, double half) {
        var own = body == null ? null : OWN.get(body);
        return own == null ? List.of() : own.apply(half);
    }
}
