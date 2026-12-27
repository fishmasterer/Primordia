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
 * @param guardBonus    extra guards it hired or posted after a defeat
 * @param guardsDownUntil the server day its downed guards are back
 * @param lastDefeatDay the server day it last lost a raid or siege, or -1
 * @param wants         three wanted items (ids) on its market board
 * @param speciality    the good it sells
 * @param wantsDay      the server day the board was last rotated
 * @param lastDay       the server day its daily action last ran
 * @param met           any town has met it (lifts the level cap)
 * @param founded       the trait it was founded with, whose look it stands in
 * @param roster        its garrison and its four voices; null musters them afresh, the same every time
 * @param dwelling      where its people live and it stands
 */
public record RivalCity(UUID id, String name, UUID species, int colour, RivalTrait trait, String dim, int x, int y, int z,
                        int ringLevel, int level, int citizens, List<TownBuilding> buildings, Stockpile stock,
                        int guardBonus, long guardsDownUntil, int guardsDown, long lastDefeatDay,
                        List<String> wants, String speciality, long wantsDay, long lastDay, boolean met, RivalTrait founded,
                        CityRoster roster, Dwelling dwelling) {
    public static final int UNPLACED = Integer.MIN_VALUE;

    /** A city as it is founded: built in its own trait's look. */
    public RivalCity(UUID id, String name, UUID species, int colour, RivalTrait trait, String dim, int x, int y, int z,
                     int ringLevel, int level, int citizens, List<TownBuilding> buildings, Stockpile stock,
                     int guardBonus, long guardsDownUntil, int guardsDown, long lastDefeatDay,
                     List<String> wants, String speciality, long wantsDay, long lastDay, boolean met) {
        this(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, trait, null, Dwelling.LAND);
    }

    /** The same city at home somewhere else. Only before it is built. */
    public RivalCity living(Dwelling where) {
        return placed() ? this : new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, where);
    }

    public RivalCity {
        founded = founded == null ? trait : founded;
        dwelling = dwelling == null ? Dwelling.LAND : dwelling;
        buildings = List.copyOf(buildings);
        wants = List.copyOf(wants);
        stock = stock == null ? Stockpile.EMPTY : stock;
        level = Math.max(1, Math.min(dev.primordia.core.civ.TownLevel.MAX, level));
        citizens = Math.max(1, citizens);
        guardBonus = Math.max(0, guardBonus);
        guardsDown = Math.max(0, guardsDown);
        if (roster == null) roster = new CityRoster(Garrisons.fit(new CityRoster(List.of(), List.of()), id, species, trait, level,
                guardsAtMost(citizens, buildings.size(), guardBonus), guardsDown, guardsDownUntil), Voice.cast(id.getMostSignificantBits()));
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
        return CitySize.of(new CitySize.State(level, citizens, districts(), landmarks()));
    }

    /** Research 9.4: 2 + citizens / 4 + buildings / 3. */
    public int strength() {
        return strength(citizens, buildings.size());
    }

    private static int strength(int citizens, int buildings) {
        return 2 + citizens / 4 + buildings / 3;
    }

    /** Those at home who can fight. Research 11.3: 2 + strength / 2, plus hired guards, less the downed ones until they're back and those who are out. */
    public int guards(long today) {
        int down = today < guardsDownUntil ? guardsDown : 0;
        return Math.max(0, guardsAtMost() - down - roster.lost(today) - roster.away(today));
    }

    /** Its guards with nobody down. */
    public int guardsAtMost() {
        return guardsAtMost(citizens, buildings.size(), guardBonus);
    }

    private static int guardsAtMost(int citizens, int buildings, int bonus) {
        return 2 + strength(citizens, buildings) / 2 + bonus;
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

    public long amount(Resource r) {
        return stock.amount(r);
    }

    // ---- changes ----------------------------------------------------------------------------------------------

    public RivalCity withRoster(CityRoster r) {
        return r.equals(roster) ? this : new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, r, dwelling);
    }

    /** With its garrison brought in line with its size, its ways and its losses; the same again if it already is. */
    public RivalCity mustered() {
        return withRoster(roster.withGarrison(Garrisons.fit(roster, id, species, trait, level, guardsAtMost(), guardsDown, guardsDownUntil)));
    }

    /** With one of a squad lost in the field: its place is filled again on day {@code until}. */
    public RivalCity withWound(UUID squad, long until, long today) {
        return withRoster(roster.healed(today).withWound(squad, until)).mustered();
    }

    public RivalCity withCaptured(UUID squad, int n, long until, long today) {
        return withRoster(roster.withCaptured(squad, n, until, today)).mustered();
    }

    public RivalCity withArmy(CityArmy army) {
        return withRoster(roster.withArmy(java.util.Optional.ofNullable(army))).mustered();
    }

    /** The city with its own people's species (a city that shared its species with another gets its own); its guards are raised anew from them. */
    public RivalCity withSpecies(UUID newSpecies) {
        return new RivalCity(id, name, newSpecies, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, new CityRoster(List.of(), roster.voices()), dwelling).mustered();
    }

    /**
     * The city with new ways ({@link CityWays}). Its streets stay as they were built: {@link #founded} keeps the
     * trait whose look it stands in.
     */
    public RivalCity withTrait(RivalTrait t) {
        return new RivalCity(id, name, species, colour, t, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling).mustered();
    }

    public RivalCity withStock(Stockpile s) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, s,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling);
    }

    public RivalCity grown(int newLevel, int newCitizens, List<TownBuilding> newBuildings, Stockpile s) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, newLevel, newCitizens, newBuildings, s,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling).mustered();
    }

    public RivalCity withBuilding(TownBuilding b, Stockpile s) {
        List<TownBuilding> list = new ArrayList<>(buildings);
        list.add(b);
        return grown(level, citizens, list, s);
    }

    public RivalCity withGuards(int bonus, long downUntil, int down, long defeatDay) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                bonus, downUntil, down, defeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling).mustered();
    }

    public RivalCity withWants(List<String> w, String spec, long day) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, w, spec, day, lastDay, met, founded, roster, dwelling);
    }

    public RivalCity withLastDay(long day) {
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, day, met, founded, roster.healed(day), dwelling).mustered();
    }

    /** The same city with room to grow as one of ring level {@code ring} does; never less room than it had. */
    public RivalCity inRing(int ring) {
        if (ring <= ringLevel) return this;
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ring, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling);
    }

    public RivalCity metNow() {
        if (met) return this;
        return new RivalCity(id, name, species, colour, trait, dim, x, y, z, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, true, founded, roster, dwelling);
    }

    public RivalCity at(int nx, int ny, int nz) {
        return new RivalCity(id, name, species, colour, trait, dim, nx, ny, nz, ringLevel, level, citizens, buildings, stock,
                guardBonus, guardsDownUntil, guardsDown, lastDefeatDay, wants, speciality, wantsDay, lastDay, met, founded, roster, dwelling);
    }
}
