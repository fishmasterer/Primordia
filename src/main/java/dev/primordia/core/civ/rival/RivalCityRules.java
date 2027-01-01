package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownLevel;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * The numbers and pure rules behind rival cities (rival-cities foundation design, reviewed by Fable). All are starting
 * values for the economy sim.
 */
public final class RivalCityRules {
    private RivalCityRules() {}

    // ---- generation -------------------------------------------------------------------------------------------

    /** Cities on a town's Atlas: 7 solo, 2 more per extra member who has come to Civilization (13.4). */
    public static int count(int players) {
        return 7 + 2 * Math.max(0, players - 1);
    }

    /** Castles near a town with so many cities round it: 3 with 7. Bannerlord has 67 with 53 towns (docs/castles.md). */
    public static int castles(int cities) {
        return Math.round(cities * 3 / 7f);
    }

    /** How many of them stand in each band: none in the nearest, one in the middle one and the rest further out. */
    public static int[] castleQuota(int castles) {
        int[] q = new int[BANDS.size()];
        q[1] = Math.min(1, castles);
        q[q.length - 1] += castles - q[1];
        return q;
    }

    /** How far round a castle no robbers lie in wait, while anybody guards it. */
    public static final int CASTLE_WATCH = 300;

    /** A castle stands no further than this from the city whose lord holds it. */
    public static final int CASTLE_REACH = 560;

    /** Where a castle of a lord's is looked for first, the {@code k}-th try: near their city, past the open land between two places. */
    public static int[] castleSite(long seed, int k, int cx, int cz, int apart) {
        double a = Math.floorMod(seed, 360) * Math.PI / 180 + k * GOLDEN, d = apart + 20 + 20 * (k % 5);
        return new int[]{(int) Math.round(cx + Math.cos(a) * d), (int) Math.round(cz + Math.sin(a) * d)};
    }

    /** A distance band of the ring, its share of the cities, and the level they start at. */
    public record Band(int from, int to, int level, int share) {
        public boolean has(double distance) {
            return distance >= from && distance < to;
        }
    }

    /** Cities and castles past the ring of a town in a world that began with them ({@link Rings#far}): more lords for every side, and none of them needed for the stage. */
    public static final int FAR_CITIES = 7, FAR_CASTLES = 3;

    /** Nearer and weaker first: villages, then palisaded towns, then stone cities. Extra cities go to the outer band. */
    public static final List<Band> BANDS = List.of(new Band(320, 560, 1, 3), new Band(560, 860, 2, 2), new Band(860, 1200, 4, 2));

    /** How many of {@code count} cities belong in each band, in band order. */
    public static int[] quota(int count) {
        int[] q = new int[BANDS.size()];
        int left = count;
        for (int i = 0; i < BANDS.size() && left > 0; i++) {
            q[i] = Math.min(left, BANDS.get(i).share());
            left -= q[i];
        }
        q[q.length - 1] += left;
        return q;
    }

    public static Optional<Band> bandAt(double distance) {
        for (Band b : BANDS) if (distance >= b.from() && distance < b.to()) return Optional.of(b);
        return Optional.empty();
    }

    /** Spacing (blocks): between cities, from a player's Town Hall, from a rival tribe camp. */
    public static final int CITY_SPACING = 256, HALL_SPACING = 192, CAMP_SPACING = 64;
    /** A rejected site is looked for again within this many blocks of the first pick. */
    public static final int RESITE = 96;
    /** A member this close meets the city. */
    public static final int MEET_RANGE = 96;

    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));

    /** The k-th candidate site in a band around a Hall, stepped by the golden angle so candidates never line up. */
    public static int[] candidate(long seed, Band band, int k, int hx, int hz) {
        Random r = new Random(seed * 31 + k * 0x9E3779B97F4A7C15L);
        double a = (seed % 360) * Math.PI / 180 + k * GOLDEN;
        double d = band.from() + r.nextDouble() * (band.to() - band.from());
        return new int[]{(int) Math.round(hx + Math.cos(a) * d), (int) Math.round(hz + Math.sin(a) * d)};
    }

    /** A site within {@link #RESITE} of a first pick, the n-th try. */
    public static int[] resite(int[] first, int n) {
        double a = n * GOLDEN, d = RESITE * Math.sqrt((n % 8 + 1) / 8.0);
        return new int[]{(int) Math.round(first[0] + Math.cos(a) * d), (int) Math.round(first[1] + Math.sin(a) * d)};
    }

    /** Open land kept between the edges of two places, however wide they are: room for both their banks and a road between. */
    public static final int BETWEEN = 110;

    /** How far apart the middles of two cities or castles stand, by half their widths. */
    public static int apart(int half, int other) {
        return Math.max(CITY_SPACING, half + other + BETWEEN);
    }

    /** Whether a city's site keeps its distance from the given cities, Halls and camps (same dimension assumed). */
    public static boolean spaced(int x, int z, List<int[]> cities, List<int[]> halls, List<int[]> camps) {
        return spaced(x, z, RivalCityLayout.USUAL_HALF, cities, halls, camps);
    }

    /** As above for a place {@code half} its width. A city is {x, z}, or {x, z, half} if it isn't as wide as cities were. */
    public static boolean spaced(int x, int z, int half, List<int[]> cities, List<int[]> halls, List<int[]> camps) {
        long wider = Math.max(0, half - RivalCityLayout.USUAL_HALF);
        for (int[] c : cities) if (near(c, x, z, apart(half, c.length > 2 ? c[2] : RivalCityLayout.USUAL_HALF))) return false;
        for (int[] h : halls) if (near(h, x, z, HALL_SPACING + wider)) return false;
        for (int[] c : camps) if (near(c, x, z, CAMP_SPACING + wider)) return false;
        return true;
    }

    private static boolean near(int[] p, int x, int z, long reach) {
        return sq(p, x, z) < reach * reach;
    }

    private static long sq(int[] p, int x, int z) {
        long dx = p[0] - x, dz = p[1] - z;
        return dx * dx + dz * dz;
    }

    // ---- starting state ---------------------------------------------------------------------------------------

    /** Houses add room above this. */
    public static final int BASE_HOUSING = 8;

    /** A city's start at a level: its citizens and buildings, sized so its {@code CitySize} matches the band. */
    public record Start(int citizens, List<TownBuilding> buildings, Stockpile stock) {}

    public static Start start(int level) {
        List<TownBuilding> b = new ArrayList<>();
        int citizens;
        if (level >= 4) {
            for (int i = 0; i < 8; i++) b.add(TownBuilding.HOUSE);
            b.addAll(List.of(TownBuilding.MARKET, TownBuilding.GRANARY, TownBuilding.BARRACKS, TownBuilding.WATCHTOWER,
                    TownBuilding.TEMPLE, TownBuilding.WORKSHOP));
            citizens = 40;
        } else if (level >= 2) {
            for (int i = 0; i < 4; i++) b.add(TownBuilding.HOUSE);
            b.addAll(List.of(TownBuilding.MARKET, TownBuilding.GRANARY, TownBuilding.BARRACKS));
            citizens = 24;
        } else {
            b.addAll(List.of(TownBuilding.HOUSE, TownBuilding.HOUSE, TownBuilding.MARKET));
            citizens = 12;
        }
        Map<Resource, Long> s = new EnumMap<>(Resource.class);
        s.put(Resource.FOOD, (long) citizens * FOOD_PER_CITIZEN * 3);
        s.put(Resource.MATERIALS, 20L * level);
        s.put(Resource.WEALTH, 5L * level);
        return new Start(citizens, b, Stockpile.of(s, Stockpile.DEFAULT_CAP));
    }

    /** The order a city raises buildings after its start. */
    public static final List<TownBuilding> BUILD_ORDER = List.of(TownBuilding.HOUSE, TownBuilding.GRANARY, TownBuilding.BARRACKS,
            TownBuilding.HOUSE, TownBuilding.WATCHTOWER, TownBuilding.TEMPLE, TownBuilding.HOUSE, TownBuilding.WORKSHOP, TownBuilding.HOUSE);

    /** The next building for a city with these buildings: the first in {@link #BUILD_ORDER} it has fewer of. */
    public static Optional<TownBuilding> nextBuilding(List<TownBuilding> have) {
        Map<TownBuilding, Integer> need = new EnumMap<>(TownBuilding.class);
        for (TownBuilding b : BUILD_ORDER) {
            need.merge(b, 1, Integer::sum);
            long got = have.stream().filter(h -> h == b).count();
            if (got < need.get(b)) return Optional.of(b);
        }
        return Optional.empty();
    }

    /** A price in money as a city's own stock pays it: a city keeps its treasure as goods worth {@link WellspringRules#MONEY_A_GOOD} each. */
    public static long goods(int money) {
        return (long) Math.ceil(money / (WellspringRules.MONEY_A_GOOD * CivTuning.now().moneyScale()));
    }

    /** What a number of those goods is worth in money. */
    public static int worth(long goods) {
        return CivTuning.money((double) goods * WellspringRules.MONEY_A_GOOD);
    }

    // ---- the day ----------------------------------------------------------------------------------------------

    /** Food a citizen eats a day, as a tribe member does. */
    public static final int FOOD_PER_CITIZEN = 6;
    /** The item share of a level cost is paid as materials at this rate. */
    public static final int ITEM_AS_MATERIALS = 4;
    /** Days after a defeat a city counts as having lost recently (9.5). */
    public static final int RECENT_DEFEAT = 3;
    /** Places it adds to its garrison after a defeat. */
    public static final int RECOVERY_GUARDS = 10;

    /** Half of what an active player's Town Chest takes in: materials max(16, citizens), wealth citizens / 4, food upkeep + 10%. */
    public static Map<Resource, Long> income(RivalCity c) {
        return income(c, 1);
    }

    /** @param tribes how much of what its tribes should bring reaches it, 0 to 1 ({@link VillageRules#share}) */
    public static Map<Resource, Long> income(RivalCity c, double tribes) {
        return income(c, tribes, 1);
    }

    /** @param market how much of the food its people buy its market has, 0 to 1 ({@link CityGoods#shelved}) */
    public static Map<Resource, Long> income(RivalCity c, double tribes, double market) {
        Map<Resource, Long> m = new EnumMap<>(Resource.class);
        m.put(Resource.MATERIALS, (long) Math.max(16, c.citizens()));
        m.put(Resource.WEALTH, (long) (c.citizens() / 4));
        m.put(Resource.FOOD, (long) Math.ceil(c.citizens() * FOOD_PER_CITIZEN * VillageRules.fed(tribes, market)));
        return m;
    }

    public static long upkeep(RivalCity c) {
        return (long) c.citizens() * FOOD_PER_CITIZEN;
    }

    /** What a city did with its day. */
    public enum Action { HUNGRY, RECOVER, BUILD, LEVEL_UP, GROW, IDLE }

    public record Step(RivalCity city, Action action) {}

    /** The highest level a city may reach now: one above its ring's level until someone has met it. */
    public static int levelCap(RivalCity c) {
        return c.met() ? TownLevel.MAX : Math.min(TownLevel.MAX, c.ringLevel() + 1);
    }

    /** Stockpile share of the next level, with the item share paid as materials. */
    public static Optional<Map<Resource, Long>> levelCost(RivalCity c) {
        return levelCost(c, TownLevel.MAX);
    }

    /** @param most the highest level its world lets it reach now ({@link RivalGrowth#level}) */
    public static Optional<Map<Resource, Long>> levelCost(RivalCity c, int most) {
        if (c.level() >= Math.min(most, levelCap(c))) return Optional.empty();
        return TownLevel.next(c.level()).map(cost -> Map.of(
                Resource.MATERIALS, (long) cost.materials() + (long) cost.itemCount() * ITEM_AS_MATERIALS,
                Resource.WEALTH, goods(TownLevel.cityMoney(cost.level()))));
    }

    /**
     * One day (9.5), first that applies: hungry, recovering from a defeat, its trait (only Builder acts outward in
     * this milestone; Martial raids, Merchant routes and Devout festivals come with the routes), then grow: build,
     * ring the bell, or add a citizen. Income comes in first, and the city eats.
     */
    public static Step day(RivalCity c, long today) {
        return day(c, today, false);
    }

    /** @param shutIn a siege camp lets nothing in, and nobody builds; {@link dev.primordia.core.civ.war.BlockadeRules} says who goes hungry */
    public static Step day(RivalCity c, long today, boolean shutIn) {
        return day(c, today, shutIn, 1);
    }

    /** @param tribes how much of what its tribes should bring reaches it, 0 to 1 */
    public static Step day(RivalCity c, long today, boolean shutIn, double tribes) {
        return day(c, today, shutIn, tribes, 1);
    }

    /** @param market how much of the food its people buy its market has, 0 to 1 */
    public static Step day(RivalCity c, long today, boolean shutIn, double tribes, double market) {
        return day(c, today, shutIn, tribes, market, CitySafety.QUIET);
    }

    /** @param safety how safe it is ({@link CitySafety}): an unsafe city earns less, and nobody moves to a lawless one */
    public static Step day(RivalCity c, long today, boolean shutIn, double tribes, double market, double safety) {
        return day(c, today, shutIn, tribes, market, safety, TownLevel.MAX);
    }

    /** @param most the highest level its world lets it reach now ({@link RivalGrowth#level}) */
    public static Step day(RivalCity c, long today, boolean shutIn, double tribes, double market, double safety, int most) {
        if (c.castle()) return castleDay(c, today, shutIn, tribes);
        Stockpile s = c.stock();
        double earns = CitySafety.income(safety);
        if (!shutIn) for (var e : income(c, tribes, market).entrySet()) s = s.add(e.getKey(), e.getKey() == Resource.FOOD ? e.getValue() : Math.round(e.getValue() * earns));
        long food = s.amount(Resource.FOOD) - upkeep(c);
        s = s.add(Resource.FOOD, -Math.min(s.amount(Resource.FOOD), upkeep(c)));
        RivalCity fed = c.withStock(s).withLastDay(today);
        if (shutIn || food < 2 * upkeep(c)) {
            int citizens = food < 0 && !shutIn ? Math.max(1, c.citizens() - 1) : c.citizens();
            return new Step(fed.grown(c.level(), citizens, c.buildings(), fed.stock()), Action.HUNGRY);
        }
        if (c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() <= RECENT_DEFEAT && c.guardBonus() < RECOVERY_GUARDS * 2)
            return new Step(fed.withGuardBonus(c.guardBonus() + RECOVERY_GUARDS), Action.RECOVER);
        Optional<Map<Resource, Long>> lvl = levelCost(fed, most);
        if (lvl.isPresent() && fed.stock().has(lvl.get()) && c.trait() != RivalTrait.BUILDER)
            return new Step(fed.grown(c.level() + 1, c.citizens(), c.buildings(), fed.stock().take(lvl.get()).orElseThrow()), Action.LEVEL_UP);
        Optional<TownBuilding> next = nextBuilding(c.buildings());
        if (next.isPresent()) {
            Map<Resource, Long> cost = Map.of(Resource.MATERIALS, (long) next.get().materials, Resource.WEALTH, goods(next.get().money()));
            if (fed.stock().has(cost)) return new Step(fed.withBuilding(next.get(), fed.stock().take(cost).orElseThrow()), Action.BUILD);
        }
        if (lvl.isPresent() && fed.stock().has(lvl.get()))
            return new Step(fed.grown(c.level() + 1, c.citizens(), c.buildings(), fed.stock().take(lvl.get()).orElseThrow()), Action.LEVEL_UP);
        if (c.citizens() < fed.housing() && food >= 3 * upkeep(c) && CitySafety.welcomes(safety))
            return new Step(fed.grown(c.level(), c.citizens() + 1, c.buildings(), fed.stock()), Action.GROW);
        return new Step(fed, Action.IDLE);
    }

    /** A castle's day: its tribes feed it, it eats, and it takes on more troops after a defeat. It never grows. */
    private static Step castleDay(RivalCity c, long today, boolean shutIn, double tribes) {
        Stockpile s = c.stock();
        if (!shutIn) s = s.add(Resource.FOOD, Math.round(income(c, tribes).get(Resource.FOOD) * CASTLE_FOOD));
        long food = s.amount(Resource.FOOD), eats = upkeep(c);
        RivalCity fed = c.withStock(s.add(Resource.FOOD, -Math.min(food, eats))).withLastDay(today);
        if (food < eats) return new Step(fed, Action.HUNGRY);
        if (c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() <= RECENT_DEFEAT && c.guardBonus() < RECOVERY_GUARDS * 2)
            return new Step(fed.withGuardBonus(c.guardBonus() + RECOVERY_GUARDS), Action.RECOVER);
        return new Step(fed, Action.IDLE);
    }

    /** What a castle pays the town that holds it a day: far less than a city, for it is held for its walls and its tribes. */
    public static final int CASTLE_PAYS = 300;

    /** A castle lays in more than it eats, and what it begins with is half as much again as a city's. */
    private static final double CASTLE_FOOD = 1.25, CASTLE_STORE = 1.5;

    /** A castle's start at a level: a city's, with a fuller store. */
    public static Start castleStart(int level) {
        Start s = start(level);
        return new Start(s.citizens(), s.buildings(), s.stock().add(Resource.FOOD, Math.round(s.stock().amount(Resource.FOOD) * (CASTLE_STORE - 1))));
    }

    /** Days a city is caught up at most after the server was off (as {@code core.sim}). */
    public static final int MAX_CATCH_UP_DAYS = dev.primordia.core.sim.Simulation.MAX_CATCH_UP_DAYS;

    public static RivalCity catchUp(RivalCity c, long today) {
        return catchUp(c, today, false);
    }

    public static RivalCity catchUp(RivalCity c, long today, boolean shutIn) {
        return catchUp(c, today, shutIn, 1);
    }

    public static RivalCity catchUp(RivalCity c, long today, boolean shutIn, double tribes) {
        return catchUp(c, today, shutIn, tribes, 1, CitySafety.QUIET);
    }

    public static RivalCity catchUp(RivalCity c, long today, boolean shutIn, double tribes, double market, double safety) {
        return catchUp(c, today, shutIn, tribes, market, safety, TownLevel.MAX);
    }

    public static RivalCity catchUp(RivalCity c, long today, boolean shutIn, double tribes, double market, double safety, int most) {
        long behind = today - c.lastDay();
        if (behind <= 0) return c;
        int days = (int) Math.min(behind, MAX_CATCH_UP_DAYS);
        RivalCity cur = c;
        for (int i = days - 1; i >= 0; i--) cur = day(cur, today - i, shutIn, tribes, market, safety, most).city();
        return cur.withLastDay(today);
    }

    // ---- relation -------------------------------------------------------------------------------------------

    /** One line on the card: a reason and its amount. */
    public record Modifier(String text, int amount) {}

    public static final int CLAIM_NEAR = 128, CLAIM_NEAR_PENALTY = -10, SHARED_ENEMY = 15;
    public static final int DELIVERY = 1, BROKE_TREATY = -50, PREACHED = -1;
    /** At or below: hostile (raids, loyalty capped). At or above: a treaty is offered. */
    public static final int HOSTILE = -50, TREATY = 50;
    /** Neither loyalty nor a bar can pass this while the relation is hostile (9.5). */
    public static final int HOSTILE_LOYALTY_CAP = 50;

    /** The standing modifiers that apply now; they hold while their cause holds and never drift. */
    public static List<Modifier> standing(RivalTrait trait, boolean claimNear) {
        List<Modifier> out = new ArrayList<>();
        if (trait.relation != 0) out.add(new Modifier(trait.displayName, trait.relation));
        if (claimNear) out.add(new Modifier("Your claim within " + CLAIM_NEAR + " blocks", CLAIM_NEAR_PENALTY));
        return out;
    }

    /** While the town has lately fought a city this one is set against. */
    public static Modifier sharedEnemy(String enemy) {
        return new Modifier("You fight its enemy " + enemy, SHARED_ENEMY);
    }

    /** The relation shown: the ledger meter plus the standing modifiers, clamped. */
    public static int relation(int meter, List<Modifier> standing) {
        int r = meter;
        for (Modifier m : standing) r += m.amount();
        return Math.max(-100, Math.min(100, r));
    }

    /** One day's drift of the ledger meter toward 0. */
    public static int drift(int meter) {
        return meter > 0 ? -1 : meter < 0 ? 1 : 0;
    }

    // ---- loyalty ----------------------------------------------------------------------------------------------

    public static final int JOIN = 100, FORCE_JOIN = 50, REBEL_BELOW = 25, REBEL_STAYS = 25;
    /** No delivery for this many online days, and the Trade bar falls {@link #DECAY} a day (9.4). */
    public static final int IDLE_DAYS = 3, DECAY = 2;
    public static final int OCCUPIED_UPKEEP = -4, VISIT = 8, PARTNER_CUT_DAYS = 3, PARTNER_CUT = -5;

    /**
     * The result of a change: the new standing, the city's race with it, how far the change went in the town's favour (what it raised
     * and what it pulled somebody else down), whether the town now holds the city, whether its Trade bar has just filled, so that it
     * can be bought ({@link CityPrice}), and who lost a lead to it.
     */
    public record Applied(CityStanding standing, CityRace race, int delta, boolean joined, boolean forSale, Optional<java.util.UUID> passed) {}

    /**
     * Applies a change from {@code source}. At a city the town holds it moves its loyalty, and whoever leads that source's bar falls
     * back by as much, but for a delivery, which counts there by its own worth ({@code Races.push}). At any other it goes to that bar of the city's race: off whoever leads it first, then to the town
     * ({@link CityRace#push}). A hostile city caps gains, and the change goes in the log. A full Influence
     * or Force bar wins the city, unless it is {@code closed} to the town. A full Trade bar only puts it up for sale.
     *
     * @param most how far a bar of the town's can go there, whatever the city thinks of it
     */
    public static Applied addLoyalty(CityStanding s, CityRace race, RivalCity c, int amount, LoyaltySource source,
                                     int relation, int most, boolean closed, boolean seatFree, long today) {
        return add(s, race, amount * CityRace.POINT, source, relation, most, closed, seatFree, today);
    }

    /** {@link #addLoyalty} of an amount in hundredths of a point. At a city the town holds only whole points count. */
    public static Applied add(CityStanding s, CityRace race, int hundredths, LoyaltySource source, int relation, int most, boolean closed, boolean seatFree, long today) {
        int scaled = Math.round(hundredths / (float) CityRace.POINT);
        int cap = Math.min(most, relation <= HOSTILE && source != LoyaltySource.SIEGE ? HOSTILE_LOYALTY_CAP : JOIN); // a storm doesn't ask what they think of it
        if (s.holds()) {
            int was = s.loyalty(), now = scaled > 0 ? Math.min(was + scaled, Math.max(cap, was)) : Math.max(0, was + scaled);
            CityStanding next = s.withLoyalty(now).logged(today, now - was, source.words, false);
            if (scaled > 0 && source.gain) next = next.gainedOn(today);
            return new Applied(next, source.delivery() ? race : race.defend(source.bar, scaled * CityRace.POINT), now - was, false, false, Optional.empty());
        }
        int had = race.at(source.bar, s.town());
        CityRace.Push p = race.push(source.bar, s.town(), hundredths, cap * CityRace.POINT);
        CityRace after = hundredths > 0 ? p.race() : race.fall(source.bar, s.town(), -hundredths);
        int now = after.at(source.bar, s.town()), delta = hundredths > 0 ? p.points() : Math.round((now - had) / (float) CityRace.POINT);
        CityStanding next = s.withBars(after.bars(s.town())).logged(today, delta, source.words, false);
        if (hundredths > 0 && source.gain && source.bar == Bar.TRADE) next = next.gainedOn(today);
        boolean full = now >= CityRace.FULL && !closed, joined = full && source.bar != Bar.TRADE;
        if (joined) next = next.won(new CityStanding.Held(source.bar.wins, today, seatFree, true), JOIN);
        return new Applied(next, joined ? CityRace.NONE : after, delta, joined, full && !joined && had < CityRace.FULL, p.passed());
    }

    /**
     * A town's online day passing for one city: its Trade bar falls without deliveries, and for a held city its upkeep.
     * Whether it then rebels is asked apart ({@link #ready}). {@code visited} is whether a member stood there that day; {@code routeRunning} whether a Partner's
     * route delivered in the last {@link #PARTNER_CUT_DAYS} days.
     */
    public static CityStanding onlineDay(CityStanding s, long onlineDay, boolean visited, boolean routeRunning) {
        return onlineDay(s, onlineDay, visited, routeRunning, false);
    }

    /** Guards an Occupied city needs posted on its land to calm it, and what they give a day (win-routes 4.6). */
    public static final int GUARDS_TO_HOLD = 2, GUARDED = 5;

    /** {@link #onlineDay(CityStanding, long, boolean, boolean)}, with whether {@link #GUARDS_TO_HOLD} guards stand posted there. */
    public static CityStanding onlineDay(CityStanding s, long onlineDay, boolean visited, boolean routeRunning, boolean guarded) {
        boolean occupied = s.held().map(h -> h.kind() == HeldKind.OCCUPIED).orElse(false);
        return onlineDay(s, onlineDay, visited, routeRunning, guarded && occupied ? GUARDED : 0, "your guards keep order");
    }

    /**
     * {@link #onlineDay(CityStanding, long, boolean, boolean)}, with the day's upkeep loyalty from guards or a governor
     * ({@link GovernorRules#upkeep}) and the words for it.
     */
    public static CityStanding onlineDay(CityStanding s, long onlineDay, boolean visited, boolean routeRunning, int upkeep, String upkeepWords) {
        if (onlineDay <= s.lastDecayDay()) return s;
        CityStanding n = s.decayedTo(onlineDay);
        if (s.held().isEmpty()) {
            int trade = s.bar(Bar.TRADE);
            if (onlineDay - s.lastGainDay() >= IDLE_DAYS && trade > 0)
                n = n.withBar(Bar.TRADE, trade - DECAY).logged(onlineDay, -Math.min(DECAY, trade), LoyaltySource.DECAY.words, false);
            return n;
        }
        CityStanding.Held h = s.held().get();
        int delta = 0;
        switch (h.kind()) {
            case OCCUPIED -> delta += OCCUPIED_UPKEEP;
            case PARTNER -> {
                if (!routeRunning) {
                    long since = s.cutSince() < 0 ? onlineDay : s.cutSince();
                    n = n.withCutSince(since);
                    if (onlineDay - since >= PARTNER_CUT_DAYS) delta += PARTNER_CUT;
                } else n = n.withCutSince(-1);
            }
            default -> {}
        }
        if (visited) delta += VISIT;
        delta += Math.max(0, upkeep);
        if (delta != 0) n = n.withLoyalty(s.loyalty() + delta).logged(onlineDay, delta,
                delta > 0 ? (visited ? "your visit" : upkeepWords) : "unrest", false);
        return n;
    }

    /** The chance each day that a city ready to rebel does, and the loyalty from which its holder is warned. */
    public static final double REBELS = 0.25;
    public static final int RESTLESS = 35;

    /** How much of its money a held city pays: all from loyalty 50, half at 25, and nothing below that. */
    public static double pays(int loyalty) {
        return loyalty < REBEL_BELOW ? 0 : Math.min(1, 0.5 + 0.5 * (loyalty - REBEL_BELOW) / 25);
    }

    /** Whether a held city would rebel if nobody stopped it: only one that was taken by force does. */
    public static boolean ready(CityStanding s) {
        return s.loyalty() < REBEL_BELOW && s.held().filter(h -> h.kind() == HeldKind.OCCUPIED).isPresent();
    }

    /** Whether this is the day that a city that is ready to rebel does. The same however often it is asked. */
    public static boolean rises(java.util.UUID city, java.util.UUID town, long onlineDay) {
        long seed = city.getMostSignificantBits() ^ Long.rotateLeft(city.getLeastSignificantBits(), 17) ^ Long.rotateLeft(town.getLeastSignificantBits(), 31) ^ onlineDay * 0x9E3779B97F4A7C15L;
        return new java.util.Random(seed ^ 0x7265626C6C6FL).nextDouble() < REBELS;
    }

    /** The city rebels: nobody holds it, and a little of its loyalty stays in the bar that won it. */
    public static CityStanding rebelled(CityStanding s, long onlineDay) {
        return s.released(REBEL_STAYS).logged(onlineDay, 0, "it rebelled", false);
    }

    // ---- tribute ----------------------------------------------------------------------------------------------

    public static final int TRIBUTE_MATERIALS = 4, UNREST_DAYS = 3;
    /** Won cities past the team's cap pay this much less each (13.4). */
    public static final double OVER_CAP = 0.10;

    /** The materials a held city sends a day (its money is {@code TownIncome.city}), minted from its level (not taken from its stockpile), by how it was won. */
    public static Map<Resource, Long> tribute(HeldKind kind, int level, long daysHeld, int overCap) {
        double m = TRIBUTE_MATERIALS * level * (kind == HeldKind.KINDRED ? 0.5 : 1);
        double f = Math.max(0, 1 - OVER_CAP * Math.max(0, overCap));
        Map<Resource, Long> out = new EnumMap<>(Resource.class);
        out.put(Resource.MATERIALS, Math.round(m * f));
        return out;
    }

    /** Won cities a team may hold before tribute falls: 7 solo, 2 more per extra member (13.4). */
    public static int wonCap(int players) {
        return count(players);
    }

    // ---- the market board -------------------------------------------------------------------------------------

    /** Every board rotates on this many days (win-routes 2.1). */
    public static final int WANTS_ROTATE = 9;

    /** Goods a market can want or sell. A city never wants what its land gives ({@code local}). */
    public static final List<String> GOODS = List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:sand",
            "minecraft:cobblestone", "minecraft:wheat", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:leather",
            "minecraft:white_wool", "minecraft:glass", "minecraft:clay_ball", "minecraft:cod", "minecraft:sugar_cane",
            "minecraft:pumpkin", "minecraft:honeycomb", "minecraft:redstone", "minecraft:coal", "minecraft:string",
            "minecraft:prismarine_shard", "minecraft:ink_sac", "minecraft:amethyst_shard", "minecraft:beef", "minecraft:porkchop"); // a contract keeps its good by its place here: only add at the end

    /** Three wants and one speciality for a board rotation, from goods not local to it; deterministic per city and rotation. */
    public static Board board(long seed, long rotation, List<String> local) {
        List<String> pool = new ArrayList<>();
        for (String g : GOODS) if (!local.contains(g)) pool.add(g);
        Random r = new Random(seed ^ (rotation * 0x2545F4914F6CDD1DL));
        java.util.Collections.shuffle(pool, r);
        String spec = local.isEmpty() ? GOODS.get(r.nextInt(GOODS.size())) : local.get(r.nextInt(local.size()));
        return new Board(List.copyOf(pool.subList(0, Math.min(3, pool.size()))), spec);
    }

    /** The board of a city by its home: one below wants only what its home can't make, and sells what it does. */
    public static Board board(long seed, long rotation, List<String> local, dev.primordia.core.dwell.Dwelling home) {
        if (LayerGoods.made(home).isEmpty()) return board(seed, rotation, local);
        Random r = new Random(seed ^ (rotation * 0x2545F4914F6CDD1DL));
        List<String> pool = new ArrayList<>(LayerGoods.lacks(home));
        java.util.Collections.shuffle(pool, r);
        return new Board(List.copyOf(pool.subList(0, 3)), LayerGoods.made(home).get(r.nextInt(LayerGoods.made(home).size())));
    }

    /**
     * The same for the bodies that live there: it never wants what they have no use for, and the first thing it wants is one they can't do without, if its home
     * doesn't make that.
     *
     * @param made what it makes ({@link dev.primordia.core.people.BodyNeeds#makes})
     */
    public static Board board(long seed, long rotation, List<String> made, dev.primordia.core.dwell.Dwelling home, dev.primordia.core.people.BodyNeeds who) {
        Board usual = board(seed, rotation, made, home);
        List<String> pool = new ArrayList<>(LayerGoods.made(home).isEmpty() ? GOODS : LayerGoods.lacks(home));
        pool.removeIf(g -> made.contains(g) || !who.wants(g));
        java.util.Collections.shuffle(pool, new Random(seed ^ (rotation * 0x2545F4914F6CDD1DL)));
        List<String> wants = new ArrayList<>(usual.wants());
        wants.removeIf(g -> !who.wants(g));
        for (String g : pool) if (wants.size() < 3 && !wants.contains(g)) wants.add(g);
        if (!wants.isEmpty() && wants.stream().noneMatch(g -> who.uses(g) > 1)) pool.stream().filter(g -> who.uses(g) > 1).findFirst().ifPresent(g -> wants.set(0, g));
        return new Board(List.copyOf(wants), usual.speciality());
    }

    public record Board(List<String> wants, String speciality) {}

    // ---- names ------------------------------------------------------------------------------------------------

    private static final String[] FIRST = {"Ash", "Bram", "Cor", "Dun", "El", "Fen", "Gar", "Hol", "Ir", "Kel", "Lun",
            "Mor", "Nes", "Or", "Pel", "Quar", "Ros", "Sil", "Tor", "Ul", "Ven", "Wyr", "Yar", "Zan"};
    private static final String[] LAST = {"ford", "holm", "wick", "mere", "stead", "gate", "barrow", "crest", "dale",
            "fell", "haven", "moor", "reach", "shaw", "thorpe", "vale", "watch", "wold"};

    /** A place name from a seed. */
    public static String name(long seed) {
        Random r = new Random(seed ^ 0x5DEECE66DL);
        return FIRST[r.nextInt(FIRST.length)] + LAST[r.nextInt(LAST.length)];
    }

    /** The trait a seed gives. */
    public static RivalTrait trait(long seed) {
        return RivalTrait.values()[(int) Math.floorMod(seed >>> 7, (long) RivalTrait.values().length)];
    }
}
