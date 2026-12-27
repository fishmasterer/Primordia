package dev.primordia.core.civ.mood;

import dev.primordia.core.civ.mood.TownMood.Band;
import dev.primordia.core.civ.mood.TownMood.Civic;
import dev.primordia.core.civ.mood.TownMood.Needs;
import dev.primordia.core.civ.mood.TownMood.Row;
import dev.primordia.core.civ.mood.TownMood.Source;

import java.util.List;
import java.util.Optional;

import static dev.primordia.core.civ.mood.MoodValue.*;

/**
 * A town's mood as it is kept. Every day in it is an online day of the town, so nothing here moves while nobody of the
 * town is on. Immutable; saved with the town.
 *
 * @param angry days in a row that dawned Angry, and {@code low} Weary or worse
 * @param civic what the town was last seen decorated with, and {@code walls} whether its wall stood
 */
public record MoodState(double mood, int angry, int low, Civic civic, boolean walls, Timed timed, Unrest unrest, Optional<Promise> promise) {
    /** What lifts or sours the mood for some days: the day of the last of each, -1 for never. */
    public record Timed(long festivalDay, int festivalStars, long partyDay, long raidDay, boolean raidBeaten) {
        public static final Timed NONE = new Timed(-1, 0, -1, -1, false);
    }

    public enum Kind { CALM, PROTEST, RIOT }

    /**
     * @param since  the day the protest or riot began
     * @param days   days of protest gone by
     * @param held   today's protest stood in the square with a member near
     * @param cause  the source they protest for, and {@code value} what it gave when they began
     */
    public record Unrest(Kind kind, long since, int days, boolean held, Source cause, int value) {
        public static final Unrest NONE = new Unrest(Kind.CALM, -1, 0, false, Source.FOOD, 0);
    }

    /** The missing thing a member promised, when, and what it gave then: it has to have risen. */
    public record Promise(Source source, long day, int value) {}

    /** A new town's: neutral. */
    public static final MoodState NEW = of(50);

    public static MoodState of(double mood) {
        return new MoodState(mood, 0, 0, Civic.NONE, false, Timed.NONE, Unrest.NONE, Optional.empty());
    }

    public MoodState {
        mood = Double.isFinite(mood) ? Math.max(0, Math.min(100, mood)) : 50;
    }

    public Band band() {
        return TownMood.band(mood);
    }

    // ---- the day's money -----------------------------------------------------------------------------------------

    /** Whether a party or festival was held on this day. */
    public boolean partying(long online) {
        return online >= 0 && (timed.partyDay == online || timed.festivalDay == online);
    }

    /** Whether the town riots: from the dawn it begins to the second dusk. */
    public boolean rioting(long online, boolean pastDusk) {
        long day = online - unrest.since;
        return unrest.kind == Kind.RIOT && (day < RIOT_DAYS.whole() - 1 || day == RIOT_DAYS.whole() - 1 && !pastDusk);
    }

    /** What the town's daily money is multiplied by: its band's, doubled by a party while happy, halved by a riot while not. */
    public double pay(long online, boolean pastDusk) {
        double p = band().pay();
        if (partying(online) && mood > NEUTRAL.get()) p *= PARTY_PAY.get();
        if (rioting(online, pastDusk) && mood < NEUTRAL.get()) p *= RIOT_PAY.get();
        return p;
    }

    /** The same with no party: what the cities a town holds make of its mood when they pay it money. */
    public double payWithoutParty(long online, boolean pastDusk) {
        return band().pay() * (rioting(online, pastDusk) && mood < NEUTRAL.get() ? RIOT_PAY.get() : 1);
    }

    /** The Renown the mood adds. */
    public int renown(long online, boolean pastDusk) {
        return rioting(online, pastDusk) ? RIOT_RENOWN.whole() : band() == Band.JOYFUL ? JOYFUL_RENOWN.whole() : 0;
    }

    // ---- what happens to it ---------------------------------------------------------------------------------------

    /** What a dawn did, for the news. */
    public enum News { NONE, PROTEST, PROTEST_OVER, RIOT, RIOT_OVER, PROMISE_KEPT, PROMISE_BROKEN }

    public record Dawn(MoodState state, List<Row> rows, News news) {}

    /** The dawn of a new online day: the mood moves a fifth of the way to where it is heading, and unrest takes its course. */
    public Dawn dawn(Needs needs, long online) {
        return dawn(needs, online, false);
    }

    /** The same, where a town whose Houses are {@code comfortable} grows unhappy half as fast. */
    public Dawn dawn(Needs needs, long online, boolean comfortable) {
        List<Row> rows = TownMood.rows(needs, this, online);
        double way = TownMood.target(rows) - mood, m = mood + way * APPROACH.get() * (comfortable && way < 0 ? 0.5 : 1);
        News news = News.NONE;
        Optional<Promise> p = promise;
        if (p.isPresent() && online - p.get().day >= PROMISE_DAYS.get()) {
            boolean kept = value(rows, p.get().source) > p.get().value;
            if (!kept) m += PROMISE_BROKEN.get();
            news = kept ? News.PROMISE_KEPT : News.PROMISE_BROKEN;
            p = Optional.empty();
        }
        MoodState s = new MoodState(m, 0, 0, needs.civic(), needs.walls(), timed, unrest, p);
        Band b = s.band();
        int a = b == Band.ANGRY ? angry + 1 : 0, l = b.atLeast(Band.RESTLESS) ? 0 : low + 1;
        Unrest u = unrest;
        switch (unrest.kind) {
            case RIOT -> {
                if (online - unrest.since >= RIOT_DAYS.get() || b.atLeast(Band.RESTLESS)) {
                    u = Unrest.NONE;
                    a = l = 0;
                    news = News.RIOT_OVER;
                }
            }
            case PROTEST -> {
                int days = unrest.days + (unrest.held ? 1 : 0);
                if (value(rows, unrest.cause) > unrest.value || b.atLeast(Band.RESTLESS)) {
                    u = Unrest.NONE;
                    a = l = 0;
                    news = News.PROTEST_OVER;
                } else if (days >= PROTEST_DAYS.get()) {
                    u = new Unrest(Kind.RIOT, online, days, false, unrest.cause, unrest.value);
                    news = News.RIOT;
                } else u = new Unrest(Kind.PROTEST, unrest.since, days, false, unrest.cause, unrest.value);
            }
            case CALM -> {
                Optional<Row> worst = worst(rows);
                // Counted from the dawn it turned: angry at two dawns is one whole day.
                if (p.isEmpty() && worst.isPresent() && (a > ANGRY_DAYS.get() || l > WEARY_DAYS.get())) {
                    u = new Unrest(Kind.PROTEST, online, 0, false, worst.get().source(), worst.get().value());
                    news = News.PROTEST;
                }
            }
        }
        return new Dawn(new MoodState(m, a, l, needs.civic(), needs.walls(), timed, u, p), rows, news);
    }

    /** What citizens would protest for: the lowest line below zero that a town can put right. */
    public static Optional<Row> worst(List<Row> rows) {
        Row worst = null;
        for (Row r : rows) if (r.source().asked && r.value() < 0 && (worst == null || r.value() < worst.value())) worst = r;
        return Optional.ofNullable(worst);
    }

    static int value(List<Row> rows, Source s) {
        for (Row r : rows) if (r.source() == s) return r.value();
        return 0;
    }

    /** The cause was put right during the day: the protesters go home. */
    public MoodState seen(List<Row> rows) {
        return unrest.kind == Kind.PROTEST && value(rows, unrest.cause) > unrest.value ? calmed() : this;
    }

    /** A protest ends and its count starts again. A riot runs its length. */
    public MoodState calmed() {
        return unrest.kind == Kind.PROTEST ? new MoodState(mood, 0, 0, civic, walls, timed, Unrest.NONE, promise) : this;
    }

    /** What the citizens asked for was put right: the mood goes up to the next band at once, and a protest ends. */
    public MoodState lifted() {
        double to = switch (band()) {
            case ANGRY -> WEARY_FROM.get();
            case WEARY -> RESTLESS_FROM.get();
            case RESTLESS -> CONTENT_FROM.get();
            case CONTENT, JOYFUL -> JOYFUL_FROM.get();
        };
        MoodState s = calmed();
        return new MoodState(Math.max(mood, to), s.angry, s.low, civic, walls, timed, s.unrest, promise);
    }

    /** A quiet day: the mood is {@code least} at worst, and a protest or a riot is over. */
    public MoodState quieted(double least) {
        return new MoodState(Math.max(mood, least), 0, 0, civic, walls, timed, Unrest.NONE, promise);
    }

    public MoodState stood() {
        return unrest.held ? this : with(new Unrest(unrest.kind, unrest.since, unrest.days, true, unrest.cause, unrest.value));
    }

    /** A member promises what the protest is for: they go home and wait. Empty if there is no protest. */
    public Optional<MoodState> promised(long online) {
        if (unrest.kind != Kind.PROTEST) return Optional.empty();
        return Optional.of(new MoodState(mood, 0, 0, civic, walls, timed, Unrest.NONE, Optional.of(new Promise(unrest.cause, online, unrest.value))));
    }

    public MoodState festival(long online, int stars) {
        return with(new Timed(online, stars, timed.partyDay, timed.raidDay, timed.raidBeaten)).calmed();
    }

    /** Online days until the next street party may be held, 0 for now. */
    public int partyWait(long online) {
        return timed.partyDay < 0 ? 0 : (int) Math.max(0, timed.partyDay + PARTY_GAP.whole() - online);
    }

    public MoodState party(long online) {
        return with(new Timed(timed.festivalDay, timed.festivalStars, online, timed.raidDay, timed.raidBeaten)).calmed();
    }

    public MoodState raid(long online, boolean beaten) {
        return with(new Timed(timed.festivalDay, timed.festivalStars, timed.partyDay, online, beaten));
    }

    private MoodState with(Timed t) {
        return new MoodState(mood, angry, low, civic, walls, t, unrest, promise);
    }

    private MoodState with(Unrest u) {
        return new MoodState(mood, angry, low, civic, walls, timed, u, promise);
    }

    // ---- who stands in the square ---------------------------------------------------------------------------------

    /** How many of a town's citizens protest: a quarter, at least two, never more than may. */
    public static int protesters(int citizens, int may) {
        return Math.min(may, Math.max(PROTEST_LEAST.whole(), (int) (citizens * PROTEST_SHARE.get())));
    }
}
