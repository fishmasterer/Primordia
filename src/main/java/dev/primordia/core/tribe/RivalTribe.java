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
 * <p>By peace there is one way: its meter, which everything done for it moves, until it offers to join
 * ({@link RivalWants}). The meter is not stored here: it is the relations ledger's between the two tribes, and so is
 * its mood, read through {@link RivalRules#mood}. A raid that beats its chief and breaks its Totem wins at once.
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
 * @param meeting     what has passed between it and the tribe on the way to joining
 */
public record RivalTribe(UUID id, UUID tribe, int index, String name, long seed, UUID species, Diet diet, int colour,
                         Tribe.Totem camp, int members, int size, int food, boolean totemStanding, long chiefDownUntil,
                         int goodwill, Raid raid, Trade trade, Trials trials, Optional<Route> wonBy, Dwelling dwelling, Meeting meeting) {
    public enum Route { RAID, TRADE, TRIALS }

    /** Raid progress: guards defeated this raid and the chief's defeats. */
    public record Raid(int guardsDefeated, int chiefDefeats) {
        public static final Raid NONE = new Raid(0, 0);
    }

    /**
     * What it was brought. {@code deliveries} is points (saved as "Deliveries": a Trader's run is one, a filled deal its
     * {@link TradeDeals.Kind#worth}); from {@link RivalRules#PACT_POINTS} its chief talks of a pact. Then the last day a
     * point came, deals lapsed in a row, whether any trade has started, and the game tick of the last counted Trader run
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
    }

    /**
     * The performances: good ones so far, and the game tick of the last, good or bad; -1 before any has been tried. (Before
     * 30 Dec 2026 the tick could be a later one, until which it heard nothing more; that is no longer looked at.)
     */
    public record Trials(int passed, long retryAt) {
        public static final Trials NONE = new Trials(0, -1);

        public boolean tried() { return passed > 0 || retryAt >= 0; }
    }

    /**
     * What has passed on the way to joining: whether its want was ever met and the last day it was; hand loads brought
     * toward a Hungry one's want and the day they came; the last day its champion won; whether the pact is paid; the
     * last day it enjoyed a song; the chief's visits; and {@code owed}, meter a rival from an older save still gets for
     * its songs and loads ({@link RivalWants#cameTo}). Days are -1 for never.
     *
     * <p>What paces a rival is what the chief does, not the calendar ({@link RivalWants.Deed}): {@code deed} is the last
     * kind of thing done for it, {@code row} how often in a row and {@code deedDay} the day of the last; {@code again} is
     * whether its want, met before, counts again already. A new day clears a row and opens the want too, so nobody is
     * ever stuck.
     */
    public record Meeting(boolean met, long metDay, int loads, long loadDay, long lostDay, boolean pact, long songDay, int visits, int owed, int songs,
                          RivalWants.Deed deed, int row, long deedDay, boolean again) {
        public static final Meeting NONE = new Meeting(false, -1, 0, -1, -1, false, -1, 0, 0, 0);

        /** One from before deeds in a row were kept: it starts with none. */
        public Meeting(boolean met, long metDay, int loads, long loadDay, long lostDay, boolean pact, long songDay, int visits, int owed, int songs) {
            this(met, metDay, loads, loadDay, lostDay, pact, songDay, visits, owed, songs, RivalWants.Deed.NONE, 0, -1, false);
        }

        /** Whether its want can be met now: never met, or something else was done for it since, or it is a later day. */
        public boolean wants(long day) { return !met || again || metDay < day; }

        /** How often in a row the chief has done this for it, with nothing else between and no new day. */
        public int row(RivalWants.Deed d, long day) { return deed == d && deedDay == day ? row : 0; }

        /** The chief did {@code n} of this ({@code n} 0: a want met, which starts a row without filling it). */
        Meeting did(RivalWants.Deed d, int n, long day, boolean opensWant) {
            return new Meeting(met, metDay, loads, loadDay, lostDay, pact, songDay, visits, owed, songs, d, row(d, day) + n, day, again || met && opensWant);
        }

        public int loadsOn(long day) { return loadDay == day ? loads : 0; }

        Meeting metOn(long day) { return new Meeting(true, day, 0, -1, lostDay, pact, songDay, visits, owed, 0, deed, row, deedDay, false); }

        Meeting withLoad(long day) { return new Meeting(met, metDay, loads + 1, day, lostDay, pact, songDay, visits, owed, songs, deed, row, deedDay, again); }

        Meeting lostOn(long day) { return new Meeting(met, metDay, loads, loadDay, day, pact, songDay, visits, owed, songs, deed, row, deedDay, again); }

        Meeting sealed() { return new Meeting(met, metDay, loads, loadDay, lostDay, true, songDay, visits, owed, songs, deed, row, deedDay, again); }

        Meeting heardOn(long day) { return new Meeting(met, metDay, loads, loadDay, lostDay, pact, day, visits, owed, songsOn(day) + 1, deed, row, deedDay, again); }

        /** Good songs it has heard on {@code day} since its want was last met. */
        public int songsOn(long day) { return songDay == day ? songs : 0; }

        Meeting visited() { return new Meeting(met, metDay, loads, loadDay, lostDay, pact, songDay, visits + 1, owed, songs, deed, row, deedDay, again); }

        public Meeting paid() { return new Meeting(met, metDay, loads, loadDay, lostDay, pact, songDay, visits, 0, songs, deed, row, deedDay, again); }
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
        if (meeting == null) meeting = Meeting.NONE;
    }

    /** A tribe the player's has yet to deal with. */
    public RivalTribe(UUID id, UUID tribe, int index, String name, long seed, UUID species, Diet diet, int colour,
                      Tribe.Totem camp, int members, int size, int food, boolean totemStanding, long chiefDownUntil,
                      int goodwill, Raid raid, Trade trade, Trials trials, Optional<Route> wonBy, Dwelling dwelling) {
        this(id, tribe, index, name, seed, species, diet, colour, camp, members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling, Meeting.NONE);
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
                totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy, where, meeting);
    }

    /** A name for a tribe whose own is {@code taken}: from its seed, so it comes out the same each time. */
    public static String otherName(long seed, java.util.function.Predicate<String> taken) {
        for (long n = 0; ; n++) {
            String name = dev.primordia.core.civ.rival.RivalCityRules.name(seed + n) + " Tribe";
            if (!taken.test(name)) return name;
        }
    }

    /** The same tribe under another name. */
    public RivalTribe called(String other) {
        return new RivalTribe(id, tribe, index, other, seed, species, diet, colour, camp, members, size, food,
                totemStanding, chiefDownUntil, goodwill, raid, trade, trials, wonBy, dwelling, meeting);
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

    /** A free tribe that somebody joined: one member more, for good. */
    public RivalTribe freeGrown() {
        return isFree() ? new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, members + 1, size + 1, food, totemStanding,
                chiefDownUntil, goodwill, raid, trade, trials, wonBy, dwelling, meeting) : this;
    }

    /** A free tribe that some left for good: so many are left when nobody is missing. */
    public RivalTribe freeShrunk(int left) {
        return isFree() ? new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, Math.min(members, left), left, food, totemStanding,
                chiefDownUntil, goodwill, raid, trade, trials, wonBy, dwelling, meeting) : this;
    }

    public boolean won() { return wonBy.isPresent(); }

    /** Camps are chosen before their chunk is loaded; {@link #UNPLACED} marks one whose blocks aren't built yet. */
    public static final int UNPLACED = Integer.MIN_VALUE;

    public boolean placed() { return camp.y() != UNPLACED; }

    /** The camp built at height {@code y}. */
    public RivalTribe placedAt(int y) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour,
                new Tribe.Totem(camp.dim(), camp.x(), y, camp.z()), members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling, meeting);
    }

    /** The unbuilt camp moved to a better site (the first one was sea or someone's build). */
    public RivalTribe movedTo(int x, int z) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour,
                new Tribe.Totem(camp.dim(), x, UNPLACED, z), members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling, meeting);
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

    /** Whether the player has dealt with it enough to have learnt its hidden trait. */
    public boolean hiddenKnown() {
        return won() || meeting.met() || goodwill > 0 || raid.guardsDefeated() + raid.chiefDefeats() > 0 || trade.deliveries() > 0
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
     * A Trader's standing run arrived (food from the store): at most one every {@link RivalRules#DELIVERY_GAP_TICKS};
     * extras are thanks, not progress. {@code day} is the world day; {@code now} the game tick. The caller keeps the
     * meter a run adds under what Traders alone can reach ({@link RivalRules#giftMeter}).
     */
    public Outcome deliver(long day, long now) {
        return deliver(day, now, false);
    }

    /**
     * As {@link #deliver(long, long)}; {@code byHand} is the current deal filled (by the chief at the Totem, or by a
     * Trader the chief handed the goods): it counts at once with no gap, warms the rival by the deal's worth, and the
     * next deal is posted. While the chief waits on a pact ({@link #pactReady}) no other deal is open.
     */
    public Outcome deliver(long day, long now, boolean byHand) {
        if (won()) return new Outcome(this, 0, 0);
        if (!byHand) {
            if (!trade.ready(now)) return new Outcome(this, 0, 0);
            Trade t = new Trade(trade.deliveries() + 1, day, trade.missedInARow(), true, now, trade.deal(), trade.dealDay());
            return new Outcome(withTrade(t), personality().deliveryMeter(), 0);
        }
        if (pactReady()) return new Outcome(this, 0, 0);
        TradeDeals.Deal d = dealOn(day);
        Trade t = new Trade(trade.deliveries() + d.worth(), day, 0, true, trade.lastTick(), trade.deal() + 1, day);
        return new Outcome(withTrade(t), dealMeter(d), 0);
    }

    /** The meter a deal is worth: a Trader's run for a plain load, and more for a big order or a rush. */
    public int dealMeter(TradeDeals.Deal d) {
        return personality().deliveryMeter() * d.worth() / TradeDeals.Kind.LOAD.worth;
    }

    /** The deal open on {@code day}: the one posted, or the next one posted today if none is yet. */
    public TradeDeals.Deal dealOn(long day) {
        long posted = trade.dealDay() < 0 ? day : trade.dealDay();
        return TradeDeals.deal(diet, nether(), seed, trade.deal(), posted);
    }

    /** Dusk for its deals: one not yet posted is posted, and one on its last day lapses and the next is posted for tomorrow. */
    public Outcome tradeDayEnd(long day) {
        if (won() || pactReady()) return new Outcome(this, 0, 0);
        if (trade.dealDay() < 0)
            return new Outcome(withTrade(new Trade(trade.deliveries(), trade.lastDay(), trade.missedInARow(), trade.started(),
                    trade.lastTick(), trade.deal(), day)), 0, 0);
        if (dealOn(day).open(day + 1)) return new Outcome(this, 0, 0);
        return new Outcome(withTrade(new Trade(trade.deliveries(), trade.lastDay(), trade.started() ? trade.missedInARow() + 1 : 0,
                trade.started(), trade.lastTick(), trade.deal() + 1, day + 1)), 0, 0);
    }

    /** What the rival trades for on {@code day}: its open deal's goods. */
    public RivalRules.Ask askToday(long day) {
        return dealOn(day).ask();
    }

    /** Enough has been traded for its chief to talk of a pact, and none is made yet. */
    public boolean pactReady() {
        return !won() && !meeting.pact() && trade.deliveries() >= RivalRules.PACT_POINTS;
    }

    /** The pact paid: a large, single warmth. */
    public Outcome sealPact() {
        if (!pactReady()) return new Outcome(this, 0, 0);
        return new Outcome(with(meeting.sealed()), RivalWants.PACT, 0);
    }

    // ---- its want, and joining --------------------------------------------------------------------------------

    /** What kind of neighbour it is. One in the Nether never comes to raid, so none there wants to be stood up to. */
    public RivalKind kind() {
        RivalKind k = RivalKind.ofIndex(index);
        return k == RivalKind.WARLIKE && nether() ? RivalKind.HUNGRY : k;
    }

    /** What a Hungry one asks for: always the same food, picked by its seed; its first goods if it trades no food. */
    public RivalRules.Ask wantAsk() {
        List<RivalRules.Ask> asks = nether() ? NetherCampRules.asksFor(diet) : RivalRules.asksFor(diet);
        List<RivalRules.Ask> food = asks.stream().filter(RivalRules::isFood).toList();
        List<RivalRules.Ask> from = food.isEmpty() ? asks : food;
        return from.get((int) Math.floorMod(seed, (long) from.size()));
    }

    /** Hand loads a Hungry one wants, however long they take: fewer once its want was met before. */
    public int wantLoads() { return meeting.met() ? RivalWants.LOADS_AGAIN : RivalWants.LOADS; }

    /** Its want was met: much the first time, less again, and only once something else was done for it (or on a later day). */
    public Outcome wantMet(long day) {
        if (won() || !meeting.wants(day)) return new Outcome(this, 0, 0);
        return new Outcome(with(meeting.metOn(day).did(kind().deed(), 0, day, false)), meeting.met() ? RivalWants.AGAIN : RivalWants.MET, 0);
    }

    /** A hand load of its want arrived: the last of them meets it. */
    public Outcome wantLoad(long day) {
        if (won() || kind() != RivalKind.HUNGRY || !meeting.wants(day)) return new Outcome(this, 0, 0);
        if (meeting.loads() + 1 >= wantLoads()) return wantMet(day);
        return new Outcome(with(meeting.withLoad(day)), 0, 0);
    }

    /** A Proud one's champion won: it will fight again at once, but only the day's first lost bout warms it, or losing would win it. */
    public Outcome championWon(long day) {
        if (won() || !fights(day)) return new Outcome(this, 0, 0);
        return new Outcome(with(meeting.lostOn(day)), meeting.lostDay() < day ? RivalWants.GOOD_FIGHT : 0, 0);
    }

    /** Whether a Proud one's champion would fight now: as often as it takes, until its want is met. */
    public boolean fights(long day) { return !won() && kind() == RivalKind.PROUD && meeting.wants(day); }

    /** The chief came to its camp. */
    public RivalTribe visited() { return won() && meeting.visits() >= RivalWants.TRAIL_VISITS ? this : with(meeting.visited()); }

    public boolean hasTrail() { return meeting.visits() >= RivalWants.TRAIL_VISITS; }

    /** The same rival with what it was owed from an older save paid. */
    public RivalTribe paidUp() { return with(meeting.paid()); }

    /** Whether it offers to join at this meter. */
    public boolean offers(int meter) { return !won() && RivalWants.offers(meter); }

    /** The chief accepts its offer: it joins by the way they mostly came to it. */
    public Outcome join(int meter) {
        return offers(meter) ? win(peaceRoute(), 0) : new Outcome(this, 0, 0);
    }

    /** How it would join by peace: by trade after a pact, or with loads and no songs; else by music. */
    public Route peaceRoute() {
        return meeting.pact() || trials.passed() == 0 && trade.deliveries() > 0 ? Route.TRADE : Route.TRIALS;
    }

    private RivalTribe with(Meeting m) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, members, size, food, totemStanding, chiefDownUntil,
                goodwill, raid, trade, trials, wonBy, dwelling, m);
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

    /** Whether it will hear a performance now: not yet won, and chief home. */
    public boolean trialOpen(long now) {
        return !won() && chiefHome(now);
    }

    /**
     * The chief played well with {@code band} kin: worth {@link RivalWants#song}, in full once and then a third, until
     * its want is met or a new day comes. A bite of food only makes it listen again: it is no way to the full worth.
     * A Proud temper takes a little more from it.
     */
    public Outcome trialPassed(long now, long day, int band) {
        if (!trialOpen(now)) return new Outcome(this, 0, 0);
        RivalTribe r = with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, new Trials(trials.passed() + 1, now), wonBy).with(meeting.heardOn(day).did(RivalWants.Deed.MUSIC, 1, day, kind() != RivalKind.MUSICAL));
        return new Outcome(r, personality().songMeter(RivalWants.songAfter(meeting.row(RivalWants.Deed.MUSIC, day), meeting.songsOn(day) > 0, band)), 0);
    }

    /** Whether another song now would do nothing: it has heard enough in a row, and none it could hear is its want. */
    public boolean heardEnough(long day) {
        return meeting.row(RivalWants.Deed.MUSIC, day) >= RivalWants.SONGS_IN_A_ROW && !(kind() == RivalKind.MUSICAL && meeting.wants(day));
    }

    /** A performance failed. It can be tried again at once, as often as the chief likes. */
    public Outcome trialFailed(long now) {
        if (!trialOpen(now)) return new Outcome(this, 0, 0);
        return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, new Trials(trials.passed(), now), wonBy), 0, 0);
    }

    // ---- gifts and the day ------------------------------------------------------------------------------------

    /** The chief carried food in. Adds goodwill (capped) and a little to the relation. */
    public Outcome gift(long day) {
        if (won()) return new Outcome(this, 0, 0);
        return new Outcome(with(members, food, totemStanding, chiefDownUntil, goodwill + personality().giftGoodwill(),
                raid, trade, trials, wonBy).with(meeting.did(RivalWants.Deed.FOOD, 1, day, kind() == RivalKind.MUSICAL)), RivalRules.METER_GIFT, 0);
    }

    /** Gifts it will still count before the chief does something else for it. */
    public int giftsLeft(long day) { return Math.max(0, RivalRules.GIFTS_IN_A_ROW - meeting.row(RivalWants.Deed.FOOD, day)); }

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

    /** How far a raid has come, out of {@link #RAID_STEPS}: its Totem broken, its chief down (one that came back must fall again). */
    public int raidSteps() { return (totemStanding ? 0 : 1) + (chiefDownUntil != 0 ? 1 : 0); }

    public static final int RAID_STEPS = 2;

    private Outcome win(Route route, int delta) {
        RivalTribe r = with(members, food, totemStanding, chiefDownUntil, goodwill, raid, trade, trials, Optional.of(route));
        return new Outcome(r, delta, RivalRules.WIN_DNA);
    }

    private RivalTribe with(int m, int f, boolean totem, long chiefDown, int gw, Raid ra, Trade tr, Trials tri, Optional<Route> won) {
        return new RivalTribe(id, tribe, index, name, seed, species, diet, colour, camp, m, size, f, totem, chiefDown, gw, ra, tr, tri, won, dwelling, meeting);
    }
}
