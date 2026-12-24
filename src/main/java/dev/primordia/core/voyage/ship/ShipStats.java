package dev.primordia.core.voyage.ship;

import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

/**
 * A ship's numbers, worked out from its modules. More mass never makes a ship faster, quicker to turn or longer in reach.
 * The scale is set so that every ship from before modules keeps exactly the numbers it had.
 *
 * @param mass        everything aboard that has weight
 * @param shield      what the Ward shield's pool holds while it is up, in hundredths of the hull ({@code Combat#capacity})
 * @param cargo       item slots, in rows of nine
 * @param pens        slots only creatures use
 * @param tank        whole units of energy held
 * @param ring        the drive's level, 0 with no drive
 * @param reach       how far it hops, in the galaxy map's distance
 * @param speed       blocks a second
 * @param turn        degrees a second
 * @param powerMade   what the reactor makes
 * @param powerWanted what everything aboard wants at full
 * @param belt        tool belt slots
 * @param carry       the mass its landing gear holds up
 * @param thrust      what its engines push with; how soon it comes to its speed
 * @param bunks       beds for crew, in rooms that can be walked to
 * @param mend        how fast knocked-out pips come back, in hundredths of the plain pace: the reactor's
 * @param thrown      the mass the drive carries its whole range
 * @param spool       how long the drive charges, in hundredths of the plain time
 * @param refill      how fast the shield's pool refills, in hundredths of the plain pace
 * @param found       how often Corsairs find it, in hundredths of the plain chance: the best part's, they don't add up
 * @param em          how long a pip an EM weapon knocked out stays out, in hundredths of the plain time
 * @param lock        how long a missile takes to lock onto it, in hundredths of the plain time
 * @param aim         how long its own missiles take to lock on, in hundredths of the plain time
 * @param rooms       the rooms that work: those that can be walked to from a bay door ({@link RoomKind})
 * @param stations    the cockpit's: how many of the crew, the pilot among them, can work a system, or 0 for no limit ({@link #works})
 */
public record ShipStats(int mass, int hull, int shield, int cargo, int pens, int seats, int tank, int ring, int reach, int speed, int turn,
                        int powerMade, int powerWanted, int belt, int carry, int thrust, int bunks, int mend, int thrown, int spool, int refill, int found, int em, int lock, int aim, java.util.Set<RoomKind> rooms, int stations) {
    public ShipStats {
        rooms = rooms.isEmpty() ? java.util.Set.of() : java.util.Collections.unmodifiableSet(java.util.EnumSet.copyOf(rooms));
    }

    /**
     * Whether whoever sits in this seat works a system. The pilot always flies; the crew stations are, in order, the
     * gunner's seat, the operator's and the engine station's ({@code stationSeat}, -1 on a ship without one), and a cockpit
     * with {@link #stations} lets the first {@code stations - 1} of those work (0, all of them). A seat past that is still a
     * seat, for riding. Starfield's cockpits have a crew-station count; this is it, on Spore's seats.
     */
    public boolean works(int seat, int stationSeat) {
        if (seat <= 0 || seat >= seats) return seat == 0;
        if (stations <= 0) return true;
        int place = 0;
        for (int s : new int[]{dev.primordia.core.voyage.BeltRules.GUNNER, dev.primordia.core.voyage.BeltRules.OPERATOR}) {
            if (s >= seats || s == stationSeat) continue;
            if (s == seat) return place < stations - 1;
            place++;
        }
        return seat == stationSeat && place < stations - 1;
    }

    /** Whether the ship has this room, and it can be walked to. */
    public boolean has(RoomKind room) {
        return rooms.contains(room);
    }

    /** No ship is slower than the first or faster than the second: the slowest and fastest there were before modules. */
    public static final int MIN_SPEED = 6, MAX_SPEED = 26;
    public static final int MIN_TURN = 30, MAX_TURN = 120;
    /** The most item slots (a double chest), seats and units of energy a ship can have. */
    public static final int MAX_CARGO = 54, MAX_SEATS = 12, MAX_ENERGY = 12;
    public static final int MIN_HULL = 10, MAX_HULL = 600;
    /** The two slots a cockpit gives and seven mounts: one for each number key. */
    public static final int MAX_BELT = 9;

    /** Speed with no thrust and no mass; each {@link #MASS_A_SPEED} of mass takes one block a second off it. */
    static final int COAST = 25, MASS_A_SPEED = 10;
    /** How fast a ship turns while its engines can swing its mass: this much with no engine, and more for each. */
    static final int TURN = 80, SWING = 130, SWING_AN_ENGINE = 100, MASS_A_DEGREE = 4;
    /** A drive throws this much mass its whole range, and more mass a shorter way. */
    static final int THROW = 480;

    public static ShipStats of(ShipLayout l) {
        int mass = 0, thrust = 0, turn = 0, seats = 0, cargo = 0, pens = 0, hull = 0, energy = 0, made = 0, wanted = 0, ring = 0, belt = 0, carry = 0,
                shield = 0, engines = 0, mend = 0, thrown = 0, spool = 0, refill = 0, quicker = 0, found = 100, em = 100, lock = 100, aim = 100, stations = 0;
        for (Placed p : l.modules()) {
            ModuleVariant v = p.variant().orElse(null);
            if (v == null) continue;
            ModuleVariant.Gives g = v.gives();
            mass += v.mass();
            wanted += v.power();
            thrust += g.thrust();
            turn += g.turn();
            seats += g.seats();
            stations = Math.max(stations, g.stations());
            cargo += g.cargo();
            pens += g.pens();
            hull += g.hull();
            energy += g.energy();
            made += g.make();
            if (g.ring() > ring) { // the drive that hops is the best aboard
                ring = g.ring();
                thrown = g.throwing();
                spool = g.spool();
            }
            belt += g.belt();
            carry += g.carry();
            if (g.shield() > shield) {
                shield = g.shield();
                refill = g.refill();
            }
            else if (v.kind() != ModuleKind.SHIELD && g.refill() > 0) quicker += g.refill() - 100; // a part that helps any shield
            mend = Math.max(mend, g.mend());
            found = Math.min(found, plain(g.found(), 100));
            em = Math.min(em, plain(g.em(), 100));
            lock = Math.max(lock, g.lock());
            aim = Math.min(aim, plain(g.aim(), 100));
            if (v.kind() == ModuleKind.ENGINE) engines++;
        }
        for (ShipPart tool : l.carried()) mass -= tool.speed * MASS_A_SPEED; // a Pulse cannon is heavy
        int bunks = 0;
        java.util.Set<RoomKind> rooms = java.util.EnumSet.noneOf(RoomKind.class);
        if (l.modules().stream().anyMatch(p -> p.variant().map(v -> v.room() != null).orElse(false)))
            for (Placed p : Rooms.walked(l, true)) {
                RoomKind r = p.variant().map(ModuleVariant::room).orElse(null);
                if (r == null) continue;
                rooms.add(r);
                bunks += r.bunks;
            }
        int speed = COAST + thrust - mass / MASS_A_SPEED;
        double range = DriveRange.of(ring);
        thrown = plain(thrown, THROW);
        return new ShipStats(mass, clamp(hull, MIN_HULL, MAX_HULL), shield, clamp(cargo, 0, MAX_CARGO), Math.max(0, pens), clamp(seats, 1, MAX_SEATS),
                clamp(energy, 1, MAX_ENERGY), ring, (int) (mass <= thrown ? range : range * thrown / mass), clamp(speed, MIN_SPEED, MAX_SPEED),
                clamp(TURN + turn - stiffness(mass, engines), MIN_TURN, MAX_TURN), made, wanted, clamp(belt, 0, MAX_BELT), carry, thrust, bunks,
                plain(mend, 100), thrown, plain(spool, 100), plain(refill, 100) + quicker, found, em, lock, aim, rooms, stations);
    }

    private static int plain(int v, int or) {
        return v > 0 ? v : or;
    }

    /** The degrees a second lost to mass the engines can't swing. */
    static int stiffness(int mass, int engines) {
        return (Math.max(0, mass - SWING - SWING_AN_ENGINE * engines) + MASS_A_DEGREE - 1) / MASS_A_DEGREE;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Full speed in blocks a tick. */
    public double perTick() {
        return speed / 20.0;
    }

    /** Chest rows the bay opens with, 0 when the ship has no hold. */
    public int rows() {
        return Math.min(6, cargo / 9);
    }

    /** Slots for creatures and items together: the holds and the pens. */
    public int room() {
        return rows() * 9 + pens;
    }
}
