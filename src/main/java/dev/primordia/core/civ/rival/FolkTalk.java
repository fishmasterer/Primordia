package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What each of a rival city's ordinary people is good for when somebody talks to them (docs/city-folk.md), as Bannerlord's
 * townsfolk and notables are: those who trade open the city's market, soldiers find you troops, a porter takes a crate, a shrine
 * takes a candle, and everybody knows the news and the way.
 */
public final class FolkTalk {
    private FolkTalk() {}

    /** Whom you talk to. All but the last two are the trades of {@link dev.primordia.core.civ.CityWards#job}. */
    public enum Folk {
        SMITH("Smith"), FARMER("Farmer"), SHRINE("Shrine keeper"), SOLDIER("Soldier"), PORTER("Porter"), STALL("Stall-holder"), MASON("Mason"), TAVERN("Tavern keeper"), GANG("Gang leader"), JAILER("Jailer"), GUARD(""), CITIZEN("");

        /** The trade's name in a city's wards, or "" for who has none. */
        public final String job;

        Folk(String job) {
            this.job = job;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether they buy and sell for the city's market. */
        public boolean trades() {
            return this == SMITH || this == FARMER || this == STALL || this == MASON;
        }

        /** Whether they keep a place of their own, day and night, and speak for nobody but themselves. */
        public boolean apart() {
            return this == TAVERN || this == GANG || this == JAILER;
        }

        /** Whether they find troops who would come along. */
        public boolean hires() {
            return this == SOLDIER || this == GUARD;
        }

        public static Optional<Folk> of(String job) {
            return List.of(values()).stream().filter(f -> !f.job.isEmpty() && f.job.equals(job)).findFirst();
        }
    }

    /** Ways to say hello each of them has. */
    public static final int HELLOS = 2;
    /** Candles a shrine takes, one offering a day from a town, what the city thinks better of the town for it, and the seconds its blessing mends whoever lit it. */
    public static final int CANDLES = 1, GOODWILL = 2, BLESSED = 60;
    /** Where a town's standing keeps the day of its last candle, plus one ({@link CityStanding#progress}). */
    public static final String ROUTE = "folk", LIT = "lit";

    /** Whether a town may light a candle today. {@code lit} is the day of its last one plus one, or 0. */
    public static boolean mayLight(int lit, long today) {
        return lit != today + 1;
    }

    /** The lang key of what somebody says first, the same all day from the same one. */
    public static String hello(Folk f, int relation, int who, long day) {
        return relation <= RivalCityRules.HOSTILE && f != Folk.GANG ? "hello.hostile" : "hello." + f.id() + "." + Math.floorMod(who + day, (long) HELLOS);
    }
}
