package dev.primordia.core.tribe;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.progress.Diet;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One rival tribe near a player's tribe: a wild species with a small camp (Totem, Den, food store) that the player
 * wins by raid, trade or the chief's trials (Tribe stage spec, "The goal: rival tribes"). Immutable; every change
 * returns an {@link Outcome} with the new record, the relation meter change for the ledger and any DNA earned.
 *
 * <p>The three routes progress side by side and the first to finish wins the rival. Its stance (friendly, wary,
 * hostile) is not stored here: it is the relations-ledger meter between the two tribes, read through
 * {@link RivalRules#mood}.
 *
 * @param tribe       the player's tribe this rival faces, or {@link #NOBODY} for a free tribe (see {@link #isFree})
 * @param index       0, 1 or 2: which wave it came in
 * @param seed        rotation seed for the daily asks and trials
 * @param species     the wild species it is made of (the founder genome's id), for the ledger and member bodies
 * @param colour      species colour for screens, 0xRRGGBB
 * @param members     living members, the chief not counted
 * @param size        starting size; regrowth never goes above it
 * @param chiefDownUntil game time the defeated chief returns (0 while the chief stands)
 * @param goodwill    banked gift goodwill, fades daily
 * @param dwelling    where its people live and its camp stands
 */
public record RivalTribe(UUID id, UUID tribe, int index, String name, long seed, UUID species, Diet diet, int colour,
                         Tribe.Totem camp, int members, int size, int food, boolean totemStanding, long chiefDownUntil,
                         int goodwill, Raid raid, Trade trade, Trials trials, Optional<Route> wonBy, Dwelling dwelling) {
    public enum Route { RAID, TRADE, TRIALS }

    /** Raid progress: guards defeated this raid and the chief's defeats. */
    public record Raid(int guardsDefeated, int chiefDefeats) {
        public static final Raid NONE = new Raid(0, 0);
    }

    /**
     * Trade route progress. {@code deliveries} is route points (saved as "Deliveries": before the Dec 2026 deals it
     * counted deliveries, six to a win), out of {@link RivalRules#TRADE_GOAL}. Then the last day a point came, deals
     * lapsed in a row, whether the route has started, and the game tick of the last counted Trader run
     * ({@link Long#MIN_VALUE} for none), for the 5-minute gap. {@code deal} is the number of the rival's current deal
     * and {@code dealDay} the day it was posted, -1 while none is posted yet ({@link TradeDeals}).
     */
    public record Trade(int deliveries, long lastDay, int missedInARow, boolean started, long lastTick, int deal, long dealDay) {
        public static final Trade NONE = new Trade(0, -1, 0, false, Long.MIN_VALUE, 0, -1);

        /** A route as saved before deals: its first deal is posted when next asked for. */
        public Trade(int deliveries, long lastDay, int missedInARow, boolean started, long lastTick) {
            this(deliveries, lastDay, missedInARow, started, lastTick, 0, -1);
        }

        /** Whether a Trader run at game tick {@code now} would count: none yet, or the gap has passed. */
        public boolean ready(long now) {
            return lastTick == Long.MIN_VALUE || now - lastTick >= RivalRules.DELIVERY_GAP_TICKS || now < lastTick;
        }

        /** Game ticks until the next Trader run can count (0 when it can now). */
        public long waitTicks(long now) {
            return ready(now) ? 0 : lastTick + RivalRules.DELIVERY_GAP_TICKS - now;
        }

        /** Whether Traders' standing runs still move it: under {@link RivalRules#TRADER_CAP}. */
        public boolean tradersHelp() { return deliveries < RivalRules.TRADER_CAP; }
    }

    /**
     * The chief's trials: passed so far, and the game tick before which no new one may start after a failure
     * ({@link RivalRules#TRIAL_RETRY_TICKS}); -1 before any has been tried.
     */
    public record Trials(int passed, long retryAt) {
        public static final Trials NONE = new Trials(0, -1);

        public boolean tried() { return passed > 0 || retryAt >= 0; }
    }

    /** The rival after a change, the ledger meter change it causes, and the DNA it pays (only on a win). */
    public record Outcome(RivalTribe rival, int meterDelta, int dna) {
        public boolean won() { return dna > 0; }
    }

    public RivalTribe {
        if (name == null || name.isBlank()) name = "Rival Tribe";
        members = Math.max(0, members);
        size = Math.max(1, size);
        food = Math.max(0, food);
        goodwill = Math.max(0, Math.min(RivalRules.GOODWILL_MAX, goodwill));
        if (raid == null) raid = Raid.NONE;
        if (trade == null) trade = Trade.NONE;
        if (trials == null) trials = Trials.NONE;
        if (wonBy == null) wonBy = Optional.empty();
        if (dwelling == null) dwelling = Dwelling.LAND;
    }

    /** A tribe of the land. */
    public RivalTribe(UUID id, UUID tribe, int index, String name, long seed, UUID species, Diet diet, int colour,
                      Tribe.Totem camp, int members, int size, int food, boolean totemStanding, long chiefDownUntil,
                      int goodwill, Raid raid, Trade trade, Trials trials, Optional<Route> wonBy) {
        this(id, tribe, index, name, seed, species, diet, colour, camp, members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, Dwelling.LAND);
    }

    /** The same tribe at home somewhere else. Only before its camp is built. */
    public RivalTribe living(Dwelling where) {
        return placed() ? this : new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, members, size, food,
                totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy, where);
    }

    /** A new rival at full size with a little food, its Totem up and its chief home. */
    public static RivalTribe appear(UUID id, UUID tribe, int index, String name, long seed, UUID species, Diet diet,
                                    int colour, Tribe.Totem camp, int size) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, size, size, RivalRules.REGROW_FOOD,
                true, 0, 0, Raid.NONE, Trade.NONE, Trials.NONE, Optional.empty());
    }

    /** The owner id of a free tribe. No player, team or tribe has it: theirs are random ids. */
    public static final UUID NOBODY = new UUID(0, 0);

    /**
     * A free tribe: an early people that stood before any player had a tribe, and faces nobody yet
     * ({@link EarlyPeoplesRules}). It is asleep: it defends its camp and mends its losses, and does nothing else.
     */
    public static RivalTribe free(UUID id, String name, long seed, UUID species, Diet diet, int colour, Tribe.Totem camp, int size) {
        return appear(id, NOBODY, 0, name, seed, species, diet, colour, camp, size);
    }

    public boolean isFree() { return NOBODY.equals(tribe); }

    /**
     * A free tribe becomes rival number {@code place} of a player's tribe. It keeps who it is and where it stands, and
     * starts whole: chief home, Totem standing and as many as the place asks for ({@code fullSize}). What was done to it
     * before counts for nothing, or a creature could soften a rival for the tribe it means to found.
     */
    public RivalTribe adoptedBy(UUID byTribe, int place, int fullSize) {
        if (!isFree() || NOBODY.equals(byTribe)) return this;
        return new RivalTribe(id, byTribe, place, name, seed, species, diet, colour, camp, Math.max(size, fullSize), Math.max(size, fullSize), food, true, 0, 0,
                Raid.NONE, Trade.NONE, Trials.NONE, Optional.empty(), dwelling);
    }

    /** A free tribe lost a member at its camp. It counts toward no raid: only a rival can be won. */
    public RivalTribe freeMemberLost() {
        return isFree() ? withMembers(members - 1) : this;
    }

    /** A free tribe's chief fell: another stands up a day later. */
    public RivalTribe freeChiefLost(long now) {
        return isFree() ? with(members, food, totemStanding, Math.max(1, now + EarlyPeoplesRules.CHIEF_BACK_TICKS), goodwill, raid, trade, trials, wonBy) : this;
    }

    /** A free tribe's Totem is gone, however that came about. */
    public RivalTribe freeTotemLost() {
        return isFree() ? with(members, food, false, chiefDownUntil, goodwill, raid, trade, trials, wonBy) : this;
    }

    /** A free tribe's dusk: one lost member is made good, never more, whatever food it has, and a fallen Totem is set up again. */
    public RivalTribe freeDusk() {
        if (!isFree() || members >= size && totemStanding) return this;
        return with(Math.min(size, members + 1), food, true, chiefDownUntil, goodwill, raid, trade, trials, wonBy);
    }

    public boolean won() { return wonBy.isPresent(); }

    /** Camps are chosen before their chunk is loaded; {@link #UNPLACED} marks one whose blocks aren't built yet. */
    public static final int UNPLACED = Integer.MIN_VALUE;

    public boolean placed() { return camp.y() != UNPLACED; }

    /** The camp built at height {@code y}. */
    public RivalTribe placedAt(int y) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour,
                new Tribe.Totem(camp.dim(), camp.x(), y, camp.z()), members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling);
    }

    /** The unbuilt camp moved to a better site (the first one was sea or someone's build). */
    public RivalTribe movedTo(int x, int z) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour,
                new Tribe.Totem(camp.dim(), x, UNPLACED, z), members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling);
    }

    public boolean chiefHome(long now) { return chiefDownUntil == 0 || (totemStanding && now >= chiefDownUntil); }

    /** Its personality: a fixed trait from its diet and a hidden one from its seed. */
    public RivalPersonality personality() {
        return RivalPersonality.of(diet, seed);
    }

    /** The meter this rival starts at, from its place among the tribe's rivals and its personality; a Nether one is rolled. */
    public int startMeter() {
        return nether() ? personality().startMeter(seed) : personality().startMeter(index, tribe, seed);
    }

    /**
     * The meter it starts at with a tribe whose Show makes this first impression ({@link TribeRules#firstImpression}):
     * warmer, but a hostile rival stays hostile, so every tribe keeps its two enemies however big a pack it settles with.
     */
    public int startMeter(int firstImpression) {
        int start = startMeter();
        int met = start + Math.max(0, firstImpression);
        return RivalRules.raids(start) ? Math.min(RivalRules.HOSTILE_METER, met) : met;
    }

    /** Whether the player has dealt with it enough to have learnt its hidden trait. */
    public boolean hiddenKnown() {
        return won() || goodwill > 0 || raid.guardsDefeated() + raid.chiefDefeats() > 0 || trade.deliveries() > 0
                || trials.tried() || !totemStanding;
    }

    // ---- raid -------------------------------------------------------------------------------------------------

    /** One of the rival's guards fell. Banked goodwill spends itself as one more guard down, once. */
    public Outcome guardDefeated() {
        return guardDefeated(RivalRules.METER_GUARD);
    }

    /** One of its raiders fell at the player's camp: the same loss, held against the tribe less. */
    public Outcome raiderDefeated() {
        return guardDefeated(RivalRules.METER_RAIDER);
    }

    private Outcome guardDefeated(int meter) {
        if (won() || members == 0) return new Outcome(this, 0, 0);
        int down = 1, gw = goodwill;
        if (gw >= RivalRules.GOODWILL_HELP && members > 1) { down = 2; gw -= RivalRules.GOODWILL_HELP; }
        RivalTribe r = with(members - down, food, totemStanding, chiefDownUntil, gw,
                new Raid(raid.guardsDefeated() + down, raid.chiefDefeats()), trade, trials, wonBy);
        return new Outcome(r, personality().attack(meter), 0);
    }

    /** The rival Totem was broken. The chief can no longer come back once defeated. */
    public Outcome totemBroken(long now) {
        if (won() || !totemStanding) return new Outcome(this, 0, 0);
        RivalTribe r = with(members, food, false, chiefDownUntil, goodwill, raid, trade, trials, wonBy);
        return r.checkRaidWin(now, personality().attack(RivalRules.METER_ATTACK));
    }

    /** The rival chief was defeated. While the Totem stands it returns after {@link RivalRules#CHIEF_RETURN_TICKS}. */
    public Outcome chiefDefeated(long now) {
        if (won()) return new Outcome(this, 0, 0);
        RivalTribe r = with(members, food, totemStanding, Math.max(1, now + RivalRules.CHIEF_RETURN_TICKS), goodwill,
                new Raid(raid.guardsDefeated(), raid.chiefDefeats() + 1), trade, trials, wonBy);
        return r.checkRaidWin(now, personality().attack(RivalRules.METER_ATTACK));
    }

    /** Clears a returned chief's down timer once it is back (call on any tick; cheap). */
    public RivalTribe tick(long now) {
        if (chiefDownUntil != 0 && totemStanding && now >= chiefDownUntil)
            return with(members, food, totemStanding, 0, goodwill, raid, trade, trials, wonBy);
        return this;
    }

    private Outcome checkRaidWin(long now, int delta) {
        if (!totemStanding && chiefDownUntil != 0) return win(Route.RAID, delta);
        return new Outcome(this, delta, 0);
    }

    /** The player's tribe stole food from the rival's store; it regrows more slowly. Returns what was taken. */
    public record Theft(RivalTribe rival, int taken, int meterDelta) {}

    public Theft stealFood() {
        int take = Math.min(food, RivalRules.STEAL_FOOD);
        if (take == 0 || won()) return new Theft(this, 0, 0);
        return new Theft(with(members, food - take, totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy),
                take, personality().attack(RivalRules.METER_THEFT));
    }

    // ---- trade ------------------------------------------------------------------------------------------------

    /** Whether the tribe can run a trade route to this rival: needs a Larder and at least one Trader. */
    public static boolean canTrade(int larders, int traders) {
        return larders > 0 && traders > 0;
    }

    /**
     * A Trader's standing run arrived (food from the store): a point, at most one every
     * {@link RivalRules#DELIVERY_GAP_TICKS} and only while {@link Trade#tradersHelp}; extras are thanks, not progress.
     * {@code day} is the world day; {@code now} the game tick.
     */
    public Outcome deliver(long day, long now) {
        return deliver(day, now, false);
    }

    /**
     * As {@link #deliver(long, long)}; {@code byHand} is the current deal filled (by the chief at the Totem, or by a
     * Trader the chief handed the goods): its worth counts at once with no gap and the next deal is posted. Neither
     * wins the rival: a full route opens the pact ({@link #pactReady}).
     */
    public Outcome deliver(long day, long now, boolean byHand) {
        if (won() || pactReady()) return new Outcome(this, 0, 0);
        if (!byHand) {
            if (!trade.ready(now) || !trade.tradersHelp()) return new Outcome(this, 0, 0);
            Trade t = new Trade(trade.deliveries() + 1, day, trade.missedInARow(), true, now, trade.deal(), trade.dealDay());
            return new Outcome(withTrade(t), personality().deliveryMeter(), 0);
        }
        TradeDeals.Deal d = dealOn(day);
        int points = Math.min(RivalRules.TRADE_GOAL, trade.deliveries() + d.worth());
        Trade t = new Trade(points, day, 0, true, trade.lastTick(), trade.deal() + 1, day);
        return new Outcome(withTrade(t), personality().deliveryMeter(), 0);
    }

    /** The deal open on {@code day}: the one posted, or the next one posted today if none is yet. */
    public TradeDeals.Deal dealOn(long day) {
        long posted = trade.dealDay() < 0 ? day : trade.dealDay();
        return TradeDeals.deal(diet, nether(), seed, trade.deal(), posted);
    }

    /**
     * Dusk for the trade route: a deal not yet posted is posted, and one on its last day lapses. A lapsed deal on a
     * started route costs a point (banked goodwill forgives it) and the next one is posted for tomorrow. Points already
     * made are otherwise kept, and nothing lapses while the pact waits.
     */
    public Outcome tradeDayEnd(long day) {
        if (won() || pactReady()) return new Outcome(this, 0, 0);
        if (trade.dealDay() < 0)
            return new Outcome(withTrade(new Trade(trade.deliveries(), trade.lastDay(), trade.missedInARow(), trade.started(),
                    trade.lastTick(), trade.deal(), day)), 0, 0);
        if (dealOn(day).open(day + 1)) return new Outcome(this, 0, 0);
        boolean forgiven = !trade.started() || goodwill >= RivalRules.GOODWILL_HELP;
        int points = forgiven ? trade.deliveries() : Math.max(0, trade.deliveries() - 1);
        Trade next = new Trade(points, trade.lastDay(), trade.started() ? trade.missedInARow() + 1 : 0, trade.started(),
                trade.lastTick(), trade.deal() + 1, day + 1);
        int gw = trade.started() && forgiven ? goodwill - RivalRules.GOODWILL_HELP : goodwill;
        return new Outcome(with(members, food, totemStanding, chiefDownUntil, gw, raid, next, trials, wonBy), 0, 0);
    }

    /** What the rival trades for on {@code day}: its open deal's goods. */
    public RivalRules.Ask askToday(long day) {
        return dealOn(day).ask();
    }

    /** The trade route is full and the rival waits on the pact with its chief. */
    public boolean pactReady() {
        return !won() && trade.deliveries() >= RivalRules.TRADE_GOAL;
    }

    /** The pact paid: the rival joins by trade. */
    public Outcome sealPact() {
        if (!pactReady()) return new Outcome(this, 0, 0);
        return win(Route.TRADE, personality().deliveryMeter());
    }

    private RivalTribe withTrade(Trade t) {
        return with(members, food, totemStanding, chiefDownUntil, goodwill, raid, t, trials, wonBy);
    }

    /** Whether this camp is in the Nether (step 3 of the Nether design): it never raids, and barters Nether goods. */
    public boolean nether() {
        return NetherCampRules.NETHER.equals(camp.dim());
    }

    // ---- music (saved as "trials", the route it replaced) -----------------------------------------------------------------------------------

    /** The instruments this rival wants to hear: more kinds the bigger it started ({@link MusicRules#wanted}). */
    public List<MusicRules.Instrument> wantedInstruments() {
        return MusicRules.wanted(size);
    }

    /** The calls of its next performance ({@link MusicRules#calls}). */
    public List<MusicRules.Instrument> nextCalls() {
        return MusicRules.calls(wantedInstruments(), seed, trials.passed(), personality().favourite());
    }

    /** Whether the chief can try a trial now: not yet won, chief home, and not catching breath after a failure. */
    public boolean trialOpen(long now) {
        return !won() && chiefHome(now) && now >= trials.retryAt();
    }

    /** Game ticks until a trial can start again after a failure (0 when it can now). */
    public long trialWaitTicks(long now) {
        return Math.max(0, trials.retryAt() - now);
    }

    /**
     * The chief played well. It is befriended once it has heard {@link RivalRules#TRIALS_TO_WIN} good performances and is
     * friendly: {@code meterAfter} is its meter with this performance's warmth added. Passes keep counting, and warming
     * it, until then.
     */
    public Outcome trialPassed(long now, int meterAfter) {
        if (!trialOpen(now)) return new Outcome(this, 0, 0);
        Trials t = new Trials(trials.passed() + 1, now);
        RivalTribe r = with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, t, wonBy);
        if (r.heardEnough() && meterAfter >= RivalRules.FRIEND_METER) return r.win(Route.TRIALS, personality().trialMeter());
        return new Outcome(r, personality().trialMeter(), 0);
    }

    /**
     * The same rival, not listening to music again before game tick {@code tick} (the next day, after a performance
     * it enjoyed or its last try that day failed: {@link RhythmRules}). Never shortens a wait already set.
     */
    public RivalTribe restingUntil(long tick) {
        return with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, new Trials(trials.passed(), Math.max(trials.retryAt(), tick)), wonBy);
    }

    /** The same rival with any music rest over by game tick {@code now} (a new day has begun). */
    public RivalTribe restedAt(long now) {
        return with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, new Trials(trials.passed(), Math.min(trials.retryAt(), now)), wonBy);
    }

    /** Whether it has heard all the music it needs, so only its mood keeps it from joining. */
    public boolean heardEnough() {
        return !won() && trials.passed() >= RivalRules.TRIALS_TO_WIN;
    }

    /** It joins if it had only its mood left to win over and {@code meter} is now friendly (a gift, a delivery, a friend's word). */
    public Outcome befriendIfReady(int meter) {
        return heardEnough() && meter >= RivalRules.FRIEND_METER ? win(Route.TRIALS, 0) : new Outcome(this, 0, 0);
    }

    /** A failed trial: a short wait before the next try, unless banked goodwill buys a retry at once. */
    public Outcome trialFailed(long now) {
        return trialFailed(now, false);
    }

    /**
     * {@link #trialFailed(long)}; with {@code drums} (the player tribe has a Drum Circle) there is no wait and no
     * goodwill is spent, so the chief can try again at once.
     */
    public Outcome trialFailed(long now, boolean drums) {
        if (!trialOpen(now)) return new Outcome(this, 0, 0);
        Trials tried = new Trials(trials.passed(), now);
        if (drums) return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, tried, wonBy), 0, 0);
        if (goodwill >= RivalRules.GOODWILL_HELP)
            return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill - RivalRules.GOODWILL_HELP,
                    raid, trade, tried, wonBy), 0, 0);
        return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade,
                new Trials(trials.passed(), now + RivalRules.TRIAL_RETRY_TICKS), wonBy), 0, 0);
    }

    // ---- gifts and the day ------------------------------------------------------------------------------------

    /** The chief carried food in. Adds goodwill (capped) and a little to the relation. */
    public Outcome gift() {
        if (won()) return new Outcome(this, 0, 0);
        return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill + personality().giftGoodwill(),
                raid, trade, trials, wonBy), RivalRules.METER_GIFT, 0);
    }

    /**
     * The rival's dusk: goodwill fades, and if it is below its size and has the food it regrows one member (Spore:
     * rivals regrow from food, so stealing it slows them). A won rival does nothing.
     */
    public RivalTribe dusk() {
        if (won()) return this;
        int m = members, f = food;
        if (totemStanding && m < size && f >= RivalRules.REGROW_FOOD) { m++; f -= RivalRules.REGROW_FOOD; }
        return with(m, f, totemStanding, chiefDownUntil, RivalRules.fade(goodwill), raid, trade, trials, wonBy);
    }

    /** The rival with a new member count (an ally that lost a member to an ignored call for help). */
    public RivalTribe withMembers(int m) {
        return with(Math.max(0, m), food, totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy);
    }

    /** Rivals gather a little food each day off-screen (one member's worth of upkeep each). */
    public RivalTribe gather(int points) {
        if (won() || points <= 0) return this;
        return with(members, food + points, totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy);
    }

    /** The rival after handing over up to {@code points} food as tribute to a tribe that outclasses it (brief T6). */
    public RivalTribe paid(int points) {
        if (won() || points <= 0) return this;
        return with(members, Math.max(0, food - points), totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy);
    }

    // ---- results ----------------------------------------------------------------------------------------------

    /** Companions that join the player after a raid win: the survivors, up to the room the tribe has. */
    public int survivorsJoining(int room) {
        return wonBy.orElse(null) == Route.RAID ? Math.max(0, Math.min(members, room)) : 0;
    }

    /** Food a day a won trade route keeps adding to the tribe. */
    public int routeFoodPerDay() {
        return wonBy.orElse(null) == Route.TRADE ? RivalRules.ROUTE_FOOD_PER_DAY : 0;
    }

    /** Food a tribe befriended by music brings as a gift each dusk (the caller checks the alliance still holds). */
    public int friendGiftFood() {
        return wonBy.orElse(null) == Route.TRIALS ? RivalRules.FRIEND_GIFT_FOOD : 0;
    }

    /** Progress on one route and its target, for screens. */
    public int progress(Route r) {
        return switch (r) {
            case RAID -> (totemStanding ? 0 : 1) + (chiefDownUntil != 0 ? 1 : 0); // a chief that came back must fall again
            case TRADE -> trade.deliveries();
            case TRIALS -> Math.min(RivalRules.TRIALS_TO_WIN, trials.passed());
        };
    }

    public static int target(Route r) {
        return switch (r) {
            case RAID -> 2;
            case TRADE -> RivalRules.TRADE_GOAL;
            case TRIALS -> RivalRules.TRIALS_TO_WIN;
        };
    }

    /** The route furthest along (by share of its target), or empty if none has started. */
    public Optional<Route> leading() {
        if (won()) return wonBy;
        Route best = null;
        double share = 0;
        for (Route r : Route.values()) {
            double s = progress(r) / (double) target(r);
            if (s > share) { share = s; best = r; }
        }
        return Optional.ofNullable(best);
    }

    private Outcome win(Route route, int delta) {
        RivalTribe r = with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, trials, Optional.of(route));
        return new Outcome(r, delta, RivalRules.WIN_DNA);
    }

    private RivalTribe with(int m, int f, boolean totem, long chiefDown, int gw, Raid ra, Trade tr, Trials tri, Optional<Route> won) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, m, size, f, totem, chiefDown, gw, ra, tr, tri, won, dwelling);
    }
}
