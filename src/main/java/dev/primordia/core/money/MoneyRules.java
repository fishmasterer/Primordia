package dev.primordia.core.money;

/** The numbers of the money, and what each move of it is for. */
public final class MoneyRules {
    private MoneyRules() {}

    /** How near another player must be to be paid, in blocks. */
    public static final int PAY_RANGE = 16;
    /** Emeralds a player may change in a day unless the server says otherwise, so farms don't flood the stage. */
    public static final int EMERALDS_A_DAY = 64;

    /** What one emerald changes into. */
    public static final int EMERALD = 50;

    // What money was earned or spent on. An add-on may use ids of its own.
    public static final String GEAR = "gear";
    public static final String SPICE_SOLD = "spice_sold", SPICE_BOUGHT = "spice_bought", ROUTE = "route", JOB = "job", FAMILY = "family", SHIP_POWER = "ship_power",
            LICENCE = "licence", SHIP = "ship", MEND = "mend", REFILL = "refill", EMBASSY = "embassy", STAR = "star", EMERALDS = "emeralds", PAID = "paid", FUND = "fund", PAID_OUT = "paid_out", MARKET = "market", FAIR = "fair", DEBUG = "debug",
            RELIC_SOLD = "relic_sold", SANCTUARY = "sanctuary", EMPIRE_GIFT = "empire_gift", PEACE = "peace", MONOLITH = "monolith", BREAKER = "breaker", TRIBUTE = "tribute", STRIKE = "strike", TURRET = "turret", CITY = "city", PARTY = "party",
            CITY_GIFT = "city_gift", CITY_FAVOUR = "city_favour", PACT = "pact", MISSION = "mission", HIRED_RAID = "hired_raid", GRAND_ACT = "grand_act", WELLSPRING = "wellspring",
            FOUNDING = "founding", WORKS = "works", HELD_CITIES = "held_cities", CRATES = "crates", TOLLS = "tolls",
            BUILDING = "building", TOWN_LEVEL = "town_level", TOWN_LOOK = "town_look", CITY_WAYS = "city_ways", CHEST = "chest", TRADE = "trade", UPKEEP = "upkeep",
            NODES = "nodes", FESTIVAL = "festival", GAMES = "games", LOOT = "loot", SOLD = "sold", TREASURY = "treasury", CHEER = "cheer", WAGES = "wages", RECRUITS = "recruits", RANSOM = "ransom", ROBBED = "robbed", STANDING = "standing", WORKSHOP = "workshop", VEHICLE = "vehicle", CARAVAN = "caravan", AGREEMENT = "agreement", PASSAGE = "passage", MARCH = "march", BRIBE = "bribe", SERVICE = "service", HEADQUARTERS = "headquarters", CONTRACTS = "contracts";

    /** Emeralds a player may still change today. */
    public static int left(int limit, long lastDay, int changedThatDay, long today) {
        return Math.max(0, lastDay == today ? limit - changedThatDay : limit);
    }
}
