package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One rival city, shared by every town that meets it (rival-cities foundation design; research 9.5 and 9.7). What
 * each town has done with it lives in {@link CityStanding}; its leaders' opinion of each town is the relations
 * ledger's (town, city) meter. Immutable.
 *
 * @param ringLevel     the level it was generated at; an unmet city never rises more than one level above it
 * @param y             ground height once built, {@link #UNPLACED} until then
 * @param buildings     the buildings it has raised, in order (they take the {@code CityPlan} plots in that order)
 * @param guardBonus    places it added to its garrison after a defeat
 * @param lastDefeatDay the server day it last lost a raid or siege, or -1
 * @param wants         three wanted items (ids) on its market board
 * @param speciality    the good it sells
 * @param wantsDay      the server day the board was last rotated
 * @param lastDay       the server day its daily action last ran
 * @param met           any town has met it (lifts the level cap)
 * @param founded       the trait it was founded with, whose look it stands in
 * @param roster        its garrison and its four voices; null raises them afresh, the same every time
 * @param dwelling      where its people live and it stands
 * @param castle        a castle (docs/castles.md): a garrison and its lord, with no market, no townspeople and no place on an Atlas
 * @param ground        the plan it is laid on, and how that is turned
 */
public record RivalCity(UUID id, String name, UUID species, int colour, RivalTrait trait, String dim, int x, int y, int z,
                        int ringLevel, int level, int citizens, List<TownBuilding> buildings, Stockpile stock,
                        int guardBonus, long lastDefeatDay,
                        List<String> wants, String speciality, long wantsDay, long lastDay, boolean met, RivalTrait founded,
                        CityRoster roster, Dwelling dwelling, boolean castle, CityGround ground) {
    public static final int UNPLACED = Integer.MIN_VALUE;

    /** A city as it is founded: built in its own trait's look. */
    public RivalCity(UUID id, String name, UUID species, int colour, RivalTrait trait, String dim, int x, int y, int z,
                     int ringLevel, int level, int citizens, List<TownBuilding> buildings, Stockpile stock,
                     int guardBonus, long lastDefeatDay,
                     List<String> wants, String speciality, long wantsDay, long lastDay, boolean met) {
        this(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, trait, null, Dwelling.LAND, false, CityGround.SQUARE);
    }

    /** The same city with this trait, and in its look. Only before it is built. */
    public RivalCity dealt(RivalTrait t) {
        return placed() ? this : new RivalCity(id, name, species, colour, t, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, t, roster, dwelling, castle, ground);
    }

    /** The same city at home somewhere else. Only before it is built. */
    public RivalCity living(Dwelling where) {
        return placed() ? this : new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, where, castle, ground);
    }

    /** The same place as a castle, founded with a garrison of its own size. */
    public RivalCity newCastle() {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, null, dwelling, true, ground);
    }

    /** The same place as a castle, with the garrison it has. */
    public RivalCity asCastle() {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, true, ground);
    }

    /** The same city laid on a plan. Only before it is built: a city that stands keeps its ground for good. */
    public RivalCity on(CityGround g) {
        return placed() ? this : withGround(g);
    }

    /** With what its plan's open edge turned out to be. */
    public RivalCity seenOpen(boolean open) {
        return ground.open() != CityGround.Open.UNSEEN ? this : withGround(ground.seen(open));
    }

    private RivalCity withGround(CityGround g) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, g);
    }

    public RivalCity {
        founded = founded == null ? trait : founded;
        dwelling = dwelling == null ? Dwelling.LAND : dwelling;
        ground = ground == null ? CityGround.SQUARE : ground;
        buildings = List.copyOf(buildings);
        wants = List.copyOf(wants);
        stock = stock == null ? Stockpile.EMPTY : stock;
        level = Math.max(1, Math.min(dev.primordia.core.civ.TownLevel.MAX, level));
        citizens = Math.max(1, citizens);
        guardBonus = Math.max(0, guardBonus);
        if (roster == null) roster = new CityRoster(Garrisons.raised(List.of(), id, species, trait, level, castle, resting(level, trait, guardBonus, castle)),
                Voice.cast(id.getMostSignificantBits()));
    }

    public boolean placed() {
        return y != UNPLACED;
    }

    public int count(TownBuilding kind) {
        int n = 0;
        for (TownBuilding b : buildings) if (b == kind) n++;
        return n;
    }

    public boolean has(TownBuilding kind) {
        return count(kind) > 0;
    }

    /** The districts its buildings name: each kind's district counts once. */
    public int districts() {
        Set<TownBuilding.District> d = EnumSet.noneOf(TownBuilding.District.class);
        for (TownBuilding b : buildings) d.add(b.district);
        return d.size();
    }

    /** A landmark stands from level 4 (section 12: one per city at city size). */
    public int landmarks() {
        return level >= 4 && has(TownBuilding.TEMPLE) ? 1 : 0;
    }

    public CitySize size() {
        if (castle) return CitySize.CASTLE;
        return CitySize.of(new CitySize.State(level, citizens, districts(), landmarks()));
    }

    /** Research 9.4: 2 + citizens / 4 + buildings / 3. */
    public int strength() {
        return strength(citizens, buildings.size());
    }

    private static int strength(int citizens, int buildings) {
        return 2 + citizens / 4 + buildings / 3;
    }

    /** Those at home who can fight. */
    public int guards(long today) {
        return roster.home(today);
    }

    /** The most troops its garrison has room for: twice what it keeps by itself, plus {@link #guardBonus}. */
    public int guardsAtMost() {
        return guardsAtMost(level, trait, guardBonus, castle);
    }

    /** The garrison it is founded with and fills by itself, by its level and its ways ({@link dev.primordia.core.civ.war.CityDefence#garrison}): half of its room. More is only what its lords leave there, so that others can still take it. */
    public int resting() {
        return resting(level, trait, guardBonus, castle);
    }

    private static int resting(int level, RivalTrait trait, int bonus, boolean castle) {
        return guardsAtMost(level, trait, 0, castle) / 2 + bonus;
    }

    /** A castle has room for two thirds of a city's: Bannerlord holds its garrisons within 500 to a town's 750. */
    private static int guardsAtMost(int level, RivalTrait trait, int bonus, boolean castle) {
        int city = 2 * dev.primordia.core.civ.war.CityDefence.garrison(level, trait);
        return (castle ? city * 2 / 3 : city) + bonus;
    }

    /** A city from before December 2026, when a garrison was 5 to 10: as full as it was then, of what it fills by itself now ({@link #resting}). */
    public RivalCity regarrisoned() {
        int was = 2 + strength() / 2 + guardBonus, have = roster.size();
        return have == 0 ? this : withRoster(roster.withGarrison(Garrisons.raised(roster.garrison(), id, species, trait, level, castle, Math.max(have, (int) Math.round(resting() * Math.min(1.0, (double) have / was))))));
    }

    /** How many live here, families and all ({@link CityRoutine#PEOPLE}): what players are told and see. {@link #citizens} is what the rules reckon by. */
    public int people() {
        return CityRoutine.people(citizens);
    }

    /** Citizens its houses have room for. */
    public int housing() {
        return RivalCityRules.BASE_HOUSING + dev.primordia.core.civ.TownEffects.CITIZENS_PER_HOUSE * count(TownBuilding.HOUSE);
    }

    public double distanceTo(int px, int pz) {
        double dx = x - px, dz = z - pz;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** How far past the edge of the city a spot is, along the nearer axis; negative inside it. */
    public double beyond(double px, double pz) {
        return ground.beyond(px - x, pz - z, size());
    }

    /** How much further its edge lies from its bell stone than a square city's does. */
    public int wider() {
        return castle || ground.planned() ? Math.max(0, reach() - RivalCityLayout.USUAL_HALF) : 0;
    }

    /**
     * Whether a spot is within a distance that the rules reckon from the middle of a square city: of a city on a plan it is
     * reckoned from the edge, so that nobody walks through the gate before they are near.
     */
    public boolean within(double px, double pz, double blocks) {
        return ground.planned() ? beyond(px, pz) <= blocks - RivalCityLayout.USUAL_HALF : Math.hypot(px - x, pz - z) <= blocks;
    }

    /** The farthest the city reaches along an axis from its bell stone. */
    public int reach() {
        return ground.reach(size());
    }

    public long amount(Resource r) {
        return stock.amount(r);
    }

    // ---- changes ----------------------------------------------------------------------------------------------

    public RivalCity withRoster(CityRoster r) {
        return r.equals(roster) ? this : new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, r, dwelling, castle, ground);
    }

    /** With its garrison at its full size and trained at once, as when it was founded. What happens in the world goes by {@link Garrisons#dawn}. */
    public RivalCity mustered() {
        return withRoster(roster.withGarrison(Garrisons.raised(roster.garrison(), id, species, trait, level, castle, resting())));
    }

    public RivalCity withGarrison(List<dev.primordia.core.civ.war.Squad> squads) {
        return withRoster(roster.withGarrison(squads));
    }

    public RivalCity withArmy(CityArmy army) {
        return withRoster(roster.withArmy(java.util.Optional.ofNullable(army)));
    }

    /** The city with its own people's species (a city that shared its species with another gets its own); its guards are raised anew from them. */
    public RivalCity withSpecies(UUID newSpecies) {
        return new RivalCity(id, name, newSpecies, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, new CityRoster(List.of(), roster.voices()), dwelling, castle, ground).mustered();
    }

    /**
     * The city with new ways ({@link CityWays}). Its streets stay as they were built: {@link #founded} keeps the
     * trait whose look it stands in.
     */
    /** The same place, for a lord who lives there and has no city of their own: under their id and with their temperament. Never saved. */
    public RivalCity as(UUID lord, RivalTrait t) {
        return new RivalCity(lord, name, species, colour, t, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity withTrait(RivalTrait t) {
        return new RivalCity(id, name, species, colour, t, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity withStock(Stockpile s) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, s,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity grown(int newLevel, int newCitizens, List<TownBuilding> newBuildings, Stockpile s) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, newLevel, newCitizens, newBuildings, s,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity withBuilding(TownBuilding b, Stockpile s) {
        List<TownBuilding> list = new ArrayList<>(buildings);
        list.add(b);
        return grown(level, citizens, list, s);
    }

    private RivalCity withDefeat(int bonus, long defeatDay) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                bonus, defeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    /** With room for more troops. */
    public RivalCity withGuardBonus(int bonus) {
        return withDefeat(bonus, lastDefeatDay);
    }

    /** It lost a raid or a siege on this day. */
    public RivalCity beaten(long day) {
        return withDefeat(guardBonus, day);
    }

    /** With {@code n} of those at home who can fight on {@code today} hurt until a day. */
    public RivalCity withHurt(int n, long until, long today) {
        return withRoster(roster.hurtAtHome(n, until, today));
    }

    /** With nobody at home who is hurt on {@code today} on their feet again before a day: there is nothing to eat. */
    public RivalCity starving(long until, long today) {
        return withRoster(roster.starving(until, today));
    }

    /** With whoever hunger laid low on their feet again by {@code day}. */
    public RivalCity fed(long day) {
        return withRoster(roster.fed(day));
    }

    public RivalCity withWants(List<String> w, String spec, long day) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, w, spec, day, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity withLastDay(long day) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, day, met, founded, roster.healed(day), dwelling, castle, ground);
    }

    /** The same city with room to grow as one of ring level {@code ring} does; never less room than it had. */
    public RivalCity inRing(int ring) {
        if (ring <= ringLevel) return this;
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ring, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }

    public RivalCity metNow() {
        if (met) return this;
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, true, founded, roster, dwelling, castle, ground);
    }

    public RivalCity at(int nx, int ny, int nz) {
        return new RivalCity(id, name, species, colour, trait, dim, nx, ny, nz, ringLevel, level, citizens, buildings, stock,
                guardBonus, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling, castle, ground);
    }
}
