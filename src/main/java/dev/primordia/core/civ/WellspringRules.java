package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.Bars;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.PreachRules;

import java.util.Optional;

/**
 * Working a wellspring as Spore's resource sites are worked, and the peaceful ways to take one from a city. It has a store that
 * refills each dawn; harvesters draw it down, carry it home and lose a share on the way, so a wellspring gives nothing until
 * someone fetches it. A city's can be bought from the city, or its guards bribed, or its people won over by preachers. Pure;
 * the numbers are {@link WellspringTuning}, and beating the guards and placing a post are {@link Wellsprings}.
 */
public final class WellspringRules {
    private WellspringRules() {}

    /** One good is worth this much of our money: what a city is paid goes into its stock as wealth at this rate. */
    public static final int MONEY_A_GOOD = 50;

    private static WellspringTuning t() {
        return WellspringTuning.now();
    }

    // ---- harvesting ---------------------------------------------------------------------------------------------

    /** What is in the store after a dawn. */
    public static int refilled(int store) {
        return Math.max(store, Math.min(t().store(), store + t().refill()));
    }

    /** The most a vehicle carries: one with a tap rig a full load, any other a little. */
    public static int most(boolean harvester) {
        return harvester ? t().loadMost() : t().cartLoad();
    }

    /** Whether a harvester sets out for home: it is full, or there is no more to be had and it has enough to be worth the way. */
    public static boolean leaves(int load, int most, int store) {
        return load >= most || store <= 0 && load >= t().loadLeast();
    }

    /** What reaches home of a load. One that is worth taking never comes to nothing, unless all of it is lost. */
    public static int delivered(int load) {
        return delivered(load, false);
    }

    /** The same, by whether there is a railway home from where it was loaded. */
    public static int delivered(int load, boolean railway) {
        double loss = railway ? Math.min(t().railLoss(), t().loss()) : t().loss();
        if (load <= 0 || loss >= 1) return 0;
        return Math.max(1, (int) Math.round(load * (1 - loss)));
    }

    /**
     * Whether a wellspring's railway still counts: a member rode a load home on it in the last days the town was online.
     *
     * @param ridden one more than the town's online day then, or 0 for never
     */
    public static boolean railway(int ridden, long today) {
        return ridden > 0 && today - (ridden - 1) < t().railDays();
    }

    /** What the city that holds a wellspring takes from its store today. */
    public static int cityTakes(int store) {
        return Math.min(Math.max(0, store), t().cityDraws());
    }

    // ---- deals --------------------------------------------------------------------------------------------------

    /** How a trader takes a wellspring from the city that holds it. */
    public enum Deal {
        /** Pays the city, which agrees to it. */
        BUY("buy"),
        /** Pays its guards, which the city hears of at dawn. */
        BRIBE("bribe");

        public final String id;

        Deal(String id) {
            this.id = id;
        }
    }

    /**
     * What is left to pay with this much of it paid already, in our money. As in Spore it costs more the more is in the store,
     * and the more cities the buyer has, its own counted.
     */
    public static int price(Deal deal, RivalTrait trait, int store, int cities, int paid, boolean inPerson) {
        double full = Math.max(0, Math.min(1, store / (double) t().store()));
        double sum = (full + 1) / 2 * (t().buy() + t().buyACity() * Math.max(1, cities)) * (deal == Deal.BUY ? 1 : t().bribe()) * (trait == RivalTrait.MERCHANT ? t().merchant() : 1) * (inPerson ? t().inPerson() : 1);
        return (int) Math.max(1, Math.round(sum * CivTuning.now().moneyScale() * (100 - Math.max(0, Math.min(100, paid))) / 100));
    }

    /** What a town wants for its own: what a city would. The two towns must agree on it. */
    public static int price(int store, int cities) {
        return price(Deal.BUY, RivalTrait.BUILDER, store, cities, 0, false);
    }

    public enum Refusal {
        /** The city doesn't think well enough of the town to sell. */
        DISLIKED,
        /** A Martial city's guards take no money from a town it is hostile to. */
        PROUD
    }

    /** Why there is no deal, by what the city thinks of the town. */
    public static Optional<Refusal> refusal(Deal deal, RivalTrait trait, int relation) {
        if (deal == Deal.BUY && relation < t().buyFrom()) return Optional.of(Refusal.DISLIKED);
        if (deal == Deal.BRIBE && trait == RivalTrait.MARTIAL && relation <= RivalCityRules.HOSTILE) return Optional.of(Refusal.PROUD);
        return Optional.empty();
    }

    /** What a bribe does to the relation at the next dawn. */
    public static int bribeRelation() {
        return t().bribeSteps() * CivTuning.now().bars().opinionStep();
    }

    // ---- the three bars -----------------------------------------------------------------------------------------

    /**
     * How far one town has got with one city's wellspring: hundredths of its people won over by preachers, and the hundredths of the
     * price it has paid. Force has nothing to keep, since the guards that are down are seen.
     */
    public record Claim(int swayed, int paid) {
        public static final Claim NONE = new Claim(0, 0);
        private static final double LISTENS = 6;

        public Claim {
            swayed = Math.max(0, swayed);
            paid = Math.max(0, Math.min(100, paid));
        }

        /** The three bars a town has at a wellspring, with this many of its guards down. */
        public Bars bars(int guardsDown) {
            return new Bars(paid, Math.min(100, swayed / Math.max(1, t().people())), 100 * guardsDown / Wellsprings.GUARDS);
        }

        /** After a tick of preaching this strong, or of drifting back. A handful in the wilds with no city about them listens better than a city's people do. */
        public Claim preached(double strength, double ease) {
            return new Claim(PreachRules.after(swayed, strength, ease * LISTENS, 0, 100 * t().people()), paid);
        }

        public boolean won() {
            return swayed >= 100 * t().people();
        }

        /** A second more of the price handed over. */
        public Claim paidOn() {
            return new Claim(swayed, paid + step());
        }

        public boolean empty() {
            return swayed == 0 && paid == 0;
        }

        /** The share of the sum still carried that goes over in the next second. */
        public int hands(int carried) {
            return paid + step() >= 100 ? carried : (int) Math.ceil(carried * (double) step() / (100 - paid));
        }

        private static int step() {
            return Math.max(1, (int) Math.ceil(100.0 / t().dealSeconds()));
        }
    }
}
