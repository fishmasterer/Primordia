package dev.primordia.core.voyage.talk;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Empires that call a pilot: a call waits to be answered, and is never more than a mark on the HUD until it is. One
 * call from each empire at a time, a few at most, and an old one lapses. Pure.
 */
public final class Calls {
    private Calls() {}

    /** Calls a pilot can have waiting, and the days one waits. */
    public static final int MOST = 4, DAYS = 3;

    public enum Kind {
        /** A pilot has come into the space of an empire their town has not met. */
        GREET(1, Say.CALL_GREET),
        /** An alliance-minded empire's first word to a town whose colonies have come near: a welcome. */
        WELCOME(1, Say.CALL_WELCOME),
        /** A plain friendly word, from an empire that likes the town but not yet enough to offer an alliance. */
        FRIENDLY(2, Say.CALL_FRIENDLY),
        /** The town did something they liked, or didn't. */
        THANKS(2, Say.CALL_THANKS), ANGER(2, Say.CALL_ANGER),
        /** Another empire has declared war on them, and they ask the town to stand with them ({@code arg} is that empire). */
        PLEA(3, Say.CALL_PLEA),
        /** An ally of long standing has given the town a star ({@code arg} is its name). */
        GIFT(3, Say.CALL_GIFT),
        /** They are close to declaring war. */
        WARNING(4, Say.CALL_WARNING),
        /** They offer an alliance: answered, it is made, with no roll. A warning from them takes its place. */
        ALLIANCE(3, Say.CALL_ALLIANCE),
        /** They have asked for peace and paid for it. */
        PEACE(5, Say.CALL_PEACE),
        /**
         * Losing, they sue for peace with a sum of their own; the town accepts or refuses ({@code arg} is sum|planet).
         * It outweighs every other call (a war call is moot once they sue) and never lapses: it waits to be seen.
         */
        SUE(7, Say.CALL_SUE),
        /** A pact's bar has filled: a star of theirs is for sale. */
        SALE(3, Say.CALL_SALE),
        /** A city of theirs is under a white flag, and the town is their ally ({@code arg} is the star's name). */
        SIEGE(5, Say.CALL_SIEGE),
        /** They have declared war. */
        WAR(6, Say.CALL_WAR),
        /**
         * A war-minded empire demands tribute ({@code arg} is the sum): paid or withheld, and withheld when its days,
         * counted only on days someone of the town was on, run out. Kept until then, like a suit for peace.
         */
        DEMAND(6, Say.CALL_DEMAND),
        /** A generous or friendly empire offers the town money ({@code arg} is the sum): taken or declined. */
        PURSE(3, Say.CALL_PURSE);

        public final int weight;
        public final Say say;
        public final String id = name().toLowerCase(Locale.ROOT);

        Kind(int weight, Say say) {
            this.weight = weight;
            this.say = say;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /**
     * @param empire who calls
     * @param day    the day they called
     * @param arg    what it is about: another empire's id, a deed or a star's name; or ""
     * @param delta  for thanks and anger, how far the deed moved the meter
     */
    public record Call(String empire, Kind kind, long day, String arg, int delta) {}

    /**
     * A new call comes in. It takes the place of a waiting one from the same empire unless that one matters more;
     * with too many waiting, the one that matters least (the oldest of those) is dropped.
     *
     * @return whether it now waits
     */
    public static boolean add(List<Call> waiting, Call call) {
        for (int i = 0; i < waiting.size(); i++) {
            Call old = waiting.get(i);
            if (!old.empire().equals(call.empire())) continue;
            if (old.kind().weight > call.kind().weight) return false;
            waiting.remove(i);
            break;
        }
        waiting.add(call);
        while (waiting.size() > MOST) {
            Call least = waiting.stream().min(Comparator.comparingInt((Call c) -> c.kind().weight).thenComparingLong(Call::day)).orElseThrow();
            waiting.remove(least);
            if (least == call) return false;
        }
        return true;
    }

    /** Drops calls that have waited too long, and returns them. */
    public static List<Call> lapse(List<Call> waiting, long today) {
        List<Call> gone = waiting.stream().filter(c -> c.kind() != Kind.SUE && c.kind() != Kind.DEMAND && today - c.day() > DAYS).toList();
        waiting.removeAll(gone);
        return gone;
    }

    public static Optional<Call> from(List<Call> waiting, String empire) {
        return waiting.stream().filter(c -> c.empire().equals(empire)).findFirst();
    }

    /** Whether a deed that moved the meter this far is worth a call about it. A visit never is. */
    public static boolean worthACall(int delta) {
        return Math.abs(delta) >= 3;
    }
}
